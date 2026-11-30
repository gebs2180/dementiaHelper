package com.dementiahelper.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dementiahelper.TestcontainersConfiguration;
import com.dementiahelper.persistence.AssignedIdEntity;
import jakarta.persistence.Entity;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.annotation.Import;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Saving a new entity always inserts: no SELECT first, and a reused id can't overwrite a row. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class AssignedIdEntityTest {

    @Autowired
    private AppUserRepository users;

    @Test
    void everyEntityKnowsWhenItIsNew() throws Exception {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Entity.class));
        var entities = scanner.findCandidateComponents("com.dementiahelper");
        // Guards against a scan that silently finds nothing; raise it as entities are added.
        assertThat(entities).hasSizeGreaterThanOrEqualTo(1);
        for (var entity : entities) {
            assertThat(AssignedIdEntity.class.isAssignableFrom(Class.forName(entity.getBeanClassName())))
                    .as(entity.getBeanClassName()).isTrue();
        }
    }

    private static AppUser user(UUID id, String subject) {
        AppUser user = new AppUser();
        ReflectionTestUtils.setField(user, "id", id);
        ReflectionTestUtils.setField(user, "subject", subject);
        ReflectionTestUtils.setField(user, "createdAt", Instant.now());
        return user;
    }

    @Test
    void aReusedIdFailsInsteadOfOverwritingTheRow() {
        UUID id = UUID.randomUUID();
        AppUser first = users.save(user(id, "auth0|first"));
        assertThat(first.isNew()).isFalse();

        assertThatThrownBy(() -> users.save(user(id, "auth0|second"))).isInstanceOf(DataIntegrityViolationException.class);
        assertThat(users.findById(id).orElseThrow().getSubject()).isEqualTo("auth0|first");
    }
}
