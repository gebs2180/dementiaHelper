package com.dementiahelper.directory;

import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * What families use, with no account (CLAUDE.md, decisions): categories, search and one listing. Takes nothing about
 * the person asking beyond the place they search from, which is used for the query and not kept.
 */
@RestController
class PublicDirectoryController {

    private final Directory directory;
    private final Search search;

    PublicDirectoryController(Directory directory, Search search) {
        this.directory = directory;
        this.search = search;
    }

    @GetMapping("/api/public/categories")
    List<Category> categories() {
        return directory.categories();
    }

    /**
     * Categories that have at least one listing families can see, in the default market or nationally, with how many.
     * The home page and the need pages use it to leave out empty sections.
     */
    @GetMapping("/api/public/category-counts")
    List<Directory.CategoryCount> categoryCounts() {
        return directory.categoryCounts();
    }

    /** Search; see {@link Search.Query} for the parameters. {@code category} may be given more than once. */
    @GetMapping("/api/public/resources")
    Search.Result search(
            @RequestParam(required = false) List<String> category,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) DementiaType dementiaType,
            @RequestParam(required = false) ResourceType type,
            @RequestParam(required = false) Format format,
            @RequestParam(required = false) String postalCode,
            @RequestParam(required = false) String county,
            @RequestParam(required = false) Double latitude,
            @RequestParam(required = false) Double longitude,
            @RequestParam(required = false) Double radiusMiles,
            @RequestParam(required = false) String market,
            @RequestParam(required = false) Integer limit,
            @RequestParam(required = false) Integer offset) {
        return search.search(new Search.Query(category, q, dementiaType, type, format, postalCode, county, latitude,
                longitude, radiusMiles, market, limit, offset));
    }

    @GetMapping("/api/public/resources/{id}")
    Listing listing(@PathVariable UUID id) {
        return directory.listing(id);
    }
}
