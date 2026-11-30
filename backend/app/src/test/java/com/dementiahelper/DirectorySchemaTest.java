package com.dementiahelper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/** The directory schema's rules from V3: seeded categories, the category join, ownership and county. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class DirectorySchemaTest {

    @Autowired
    private JdbcClient jdbc;

    private UUID resource(String market, String county, String ownership) {
        jdbc.sql("insert into source (code, name, kind, auto_publish, created_at) values ('test', 'Test source', 'HAND', true, now())"
                + " on conflict do nothing").update();
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                        insert into resource (id, source, source_id, type, name, formats, market, county, ownership, created_at, updated_at)
                        values (?, 'test', ?, 'SUPPORT_GROUP', 'Test Support Group', array['IN_PERSON'], ?, ?, ?, now(), now())
                        """)
                .params(id, id.toString(), market, county, ownership).update();
        return id;
    }

    @Test
    void theCategoriesAreSeeded() {
        assertThat(jdbc.sql("select code from category order by sort_order").query(String.class).list()).containsExactly(
                "helpline", "support_group", "care_consultation", "home_care", "adult_day", "placement_advice",
                "residential_care", "hospice", "respite", "legal", "insurance_medicare", "benefits_waivers", "veterans",
                "caregiver_education", "disease_education", "clinical_trial", "specialist");
    }

    @Test
    void aResourceHasSeveralCategoriesFromTheList() {
        UUID id = resource("columbus-oh", "Franklin", "NONPROFIT");
        jdbc.sql("insert into resource_category (resource_id, category) values (?, 'support_group'), (?, 'caregiver_education')")
                .params(id, id).update();

        assertThat(jdbc.sql("select count(*) from resource_category where resource_id = ?").param(id).query(Integer.class).single())
                .isEqualTo(2);
        assertThatThrownBy(() -> jdbc.sql("insert into resource_category (resource_id, category) values (?, 'not_a_category')")
                .param(id).update()).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void ownershipIsOneOfThreeOrUnknown() {
        resource("columbus-oh", "Franklin", null);
        resource("columbus-oh", "Delaware", "FOR_PROFIT");
        assertThatThrownBy(() -> resource("columbus-oh", "Franklin", "CHARITY"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aCountyNeedsAMarket() {
        resource("columbus-oh", null, null); // makes sure the test source exists
        assertThatThrownBy(() -> jdbc.sql("""
                        insert into resource (id, source, source_id, type, name, formats, county, created_at, updated_at)
                        values (gen_random_uuid(), 'test', gen_random_uuid()::text, 'HELPLINE', 'Test Helpline', array['PHONE'],
                          'Franklin', now(), now())
                        """).update())
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("resource_county_needs_market");
    }
}
