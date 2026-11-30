package com.dementiahelper;

import com.dementiahelper.directory.DementiaType;
import com.dementiahelper.directory.Format;
import com.dementiahelper.directory.Ownership;
import com.dementiahelper.directory.ResourceInput;
import com.dementiahelper.directory.ResourceType;
import java.util.List;

/** Obviously fake listings for tests: "Test ..." names and 555 numbers. Never real resource data. */
public final class TestListings {

    private TestListings() {
    }

    /** A national phone helpline. */
    public static ResourceInput helpline(String name) {
        return new ResourceInput(ResourceType.HELPLINE, name, "A fake helpline for tests.", List.of("helpline"),
                List.of(DementiaType.ALL), List.of(Format.PHONE), null, null, null, null, null, null, null,
                "555-0100", null, null, "24 hours", null, Ownership.NONPROFIT, null);
    }

    /** An in-person support group in {@code market}, with no location. */
    public static ResourceInput supportGroup(String name, String market) {
        return new ResourceInput(ResourceType.SUPPORT_GROUP, name, "A fake support group for tests.",
                List.of("support_group"), List.of(DementiaType.ALL), List.of(Format.IN_PERSON), market, null, null,
                "100 Test Street", "Testville", "OH", "00000", "555-0101", "https://example.test/group", null,
                "Second Tuesday, 6 pm", null, null, null);
    }

    public static ResourceInput with(ResourceInput r, String summary) {
        return new ResourceInput(r.type(), r.name(), summary, r.categories(), r.dementiaTypes(), r.formats(), r.market(),
                r.county(), r.location(), r.addressLine(), r.city(), r.region(), r.postalCode(), r.phone(), r.website(),
                r.email(), r.hours(), r.sourceUrl(), r.ownership(), r.disclosure());
    }

    /** A listing of {@code type} in category {@code category}, placed by the arguments. */
    public static ResourceInput place(ResourceType type, String name, String category, List<DementiaType> dementiaTypes,
                                      List<Format> formats, String market, String county, ResourceInput.Point location,
                                      Ownership ownership, String disclosure) {
        return new ResourceInput(type, name, null, List.of(category), dementiaTypes, formats, market, county, location,
                null, null, null, null, "555-0199", null, null, null, null, ownership, disclosure);
    }
}
