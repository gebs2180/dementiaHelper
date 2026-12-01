package com.dementiahelper.ingest;

import com.dementiahelper.api.ApiException;
import com.dementiahelper.directory.DementiaType;
import com.dementiahelper.directory.Directory;
import com.dementiahelper.directory.Format;
import com.dementiahelper.directory.Ownership;
import com.dementiahelper.directory.ResourceInput;
import com.dementiahelper.directory.ResourceType;
import com.dementiahelper.review.ProposedChanges;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Loads the researched seed list ({@code docs/research/seed-verified.csv}, columns described in
 * {@code seed-verified.md}) into the review queue as CREATE proposals from the {@code seed-research} source. Nothing
 * goes live: each row waits for a reviewer, who sees the source page, the date it was checked and the research notes.
 *
 * <p>Rows are taken as written. A row that doesn't parse or doesn't pass the directory's rules is reported and skipped,
 * never fixed. Only {@code verified} and {@code changed} rows are proposed: both were read from the organization's own
 * page; {@code changed} only means the page differs from the clinic handout. {@code not-found} rows are skipped.
 *
 * <p>Safe to run again: a row is skipped if it already has a listing, already waits with the same content, or was
 * rejected with the same content. A row whose content changed replaces its pending proposal.
 */
@Service
public class SeedImport {

    public static final String SOURCE = "seed-research";
    static final int MAX_BYTES = 1_000_000;

    private static final Logger log = LoggerFactory.getLogger(SeedImport.class);
    private static final ZoneId PILOT_ZONE = ZoneId.of("America/New_York");
    private static final List<String> COLUMNS = List.of("name", "category", "dementia_types", "ownership", "disclosure",
            "phone", "url", "address", "county", "national", "hours", "cost", "description_plain", "source_url",
            "verified_on", "status", "notes");
    /** "3776 S High St, Columbus, OH 43207" (the street part may itself hold commas). */
    private static final Pattern ADDRESS = Pattern.compile("^(.+),\\s*([^,]+),\\s*([A-Z]{2})\\s+(\\d{5})(?:-\\d{4})?$");
    private static final Pattern ONLINE = Pattern.compile("(?i)\\b(online|video|virtual)\\b");

    /**
     * What an import did (or, for a dry run, would do).
     *
     * @param rows          data rows in the file
     * @param proposed      new proposals now waiting for review
     * @param replaced      of those, how many replaced a pending proposal for the same row whose content changed
     * @param alreadyPending rows already waiting for review with the same content
     * @param alreadyListed rows that already have a listing (approved earlier)
     * @param rejectedBefore rows a reviewer already rejected with the same content
     * @param skipped       rows not proposed because of their status, or because they don't parse or validate
     */
    public record Result(boolean dryRun, int rows, int proposed, int replaced, int alreadyPending, int alreadyListed,
                         int rejectedBefore, List<Skip> skipped) {
    }

    /** A row left out, with the line it starts on in the file. */
    public record Skip(int line, String name, String reason) {
    }

    /** One row, ready to propose. */
    record Candidate(String sourceId, ResourceInput input, String note, Instant verifiedAt) {
    }

    /** A row that can't be proposed. */
    static final class RowProblem extends Exception {
        RowProblem(String message) {
            super(message);
        }
    }

    private final Directory directory;
    private final ProposedChanges proposals;

    SeedImport(Directory directory, ProposedChanges proposals) {
        this.directory = directory;
        this.proposals = proposals;
    }

    /** Imports the CSV text. 400 if it isn't the seed file's shape at all (no header, missing columns, bad quoting). */
    public Result run(String csv, boolean dryRun) {
        if (csv != null && csv.length() > MAX_BYTES) {
            throw invalid("The file is too big for the seed list (at most 1 MB)");
        }
        List<Csv.Row> rows;
        try {
            rows = Csv.parse(csv);
        } catch (IllegalArgumentException e) {
            throw invalid(e.getMessage());
        }
        if (rows.isEmpty()) {
            throw invalid("The file is empty");
        }
        List<String> header = rows.getFirst().fields().stream().map(h -> h.trim().toLowerCase(Locale.ROOT)).toList();
        List<String> missing = COLUMNS.stream().filter(c -> !header.contains(c)).toList();
        if (!missing.isEmpty()) {
            throw invalid("This isn't the seed list: missing columns " + String.join(", ", missing));
        }

        Map<String, Directory.PostalPlace> places = directory.postalPlaces();
        Map<String, ProposedChanges.Proposal> pending = proposals.pendingFromSource(SOURCE);
        Set<String> seen = new HashSet<>();
        List<Skip> skipped = new ArrayList<>();
        int proposed = 0;
        int replaced = 0;
        int alreadyPending = 0;
        int alreadyListed = 0;
        int rejectedBefore = 0;
        int dataRows = 0;

        for (Csv.Row row : rows.subList(1, rows.size())) {
            dataRows++;
            Map<String, String> r = new HashMap<>();
            for (int i = 0; i < header.size(); i++) {
                r.put(header.get(i), i < row.fields().size() ? row.fields().get(i).trim() : "");
            }
            String name = r.get("name");
            if (row.fields().size() != header.size()) {
                skipped.add(new Skip(row.line(), name, "has " + row.fields().size() + " columns, the header has "
                        + header.size()));
                continue;
            }
            String status = r.get("status").toLowerCase(Locale.ROOT);
            if (!status.equals("verified") && !status.equals("changed")) {
                skipped.add(new Skip(row.line(), name, status.equals("not-found")
                        ? "not-found: no official page confirmed it"
                        : "status \"" + r.get("status") + "\" is not verified or changed"));
                continue;
            }
            Candidate c;
            try {
                c = candidate(r, places);
            } catch (RowProblem e) {
                skipped.add(new Skip(row.line(), name, e.getMessage()));
                continue;
            }
            if (!seen.add(c.sourceId())) {
                skipped.add(new Skip(row.line(), name, "another row above has the same name"));
                continue;
            }
            if (directory.hasListing(SOURCE, c.sourceId())) {
                alreadyListed++;
                continue;
            }
            ProposedChanges.Proposal waiting = pending.get(c.sourceId());
            if (waiting != null && waiting.proposed().equals(c.input())
                    && Objects.equals(waiting.verifiedAt(), c.verifiedAt())
                    && Objects.equals(waiting.proposalNote(), c.note())) {
                alreadyPending++;
                continue;
            }
            if (proposals.wasRejected(SOURCE, c.sourceId(), ProposedChanges.Kind.CREATE, c.input())) {
                rejectedBefore++;
                continue;
            }
            if (waiting != null) {
                replaced++;
                if (!dryRun) {
                    proposals.supersedeFromSource(SOURCE, c.sourceId());
                }
            }
            if (!dryRun) {
                try {
                    proposals.proposeCreateFromSource(SOURCE, c.sourceId(), c.input(), c.note(), c.verifiedAt());
                } catch (ApiException e) {
                    skipped.add(new Skip(row.line(), name, e.getReason()));
                    continue;
                }
            }
            proposed++;
        }
        Result result = new Result(dryRun, dataRows, proposed, replaced, alreadyPending, alreadyListed, rejectedBefore,
                List.copyOf(skipped));
        log.info("Seed import{}: {} rows, {} proposed ({} replacing older ones), {} already waiting, {} already listed, "
                        + "{} rejected before, {} skipped", dryRun ? " (dry run)" : "", result.rows(), result.proposed(),
                result.replaced(), result.alreadyPending(), result.alreadyListed(), result.rejectedBefore(),
                result.skipped().size());
        return result;
    }

    /** Maps one row to a listing, as written. Throws RowProblem for anything that doesn't parse or validate. */
    Candidate candidate(Map<String, String> r, Map<String, Directory.PostalPlace> places) throws RowProblem {
        String name = r.get("name");
        if (name.isEmpty()) {
            throw new RowProblem("has no name");
        }
        String category = r.get("category");
        List<String> mapping = new ArrayList<>();

        ResourceType type = switch (category) {
            case "helpline" -> ResourceType.HELPLINE;
            case "support_group" -> ResourceType.SUPPORT_GROUP;
            case "specialist", "disease_education", "home_care", "placement_advice" -> ResourceType.ORGANIZATION;
            default -> ResourceType.PROGRAM;
        };

        Set<DementiaType> types = new LinkedHashSet<>();
        String rawTypes = r.get("dementia_types");
        for (String t : rawTypes.toLowerCase(Locale.ROOT).split(";")) {
            switch (t.trim()) {
                case "all" -> types.add(DementiaType.ALL);
                case "lbd", "pdd" -> types.add(DementiaType.LEWY_BODY);
                case "ftd" -> types.add(DementiaType.FTD);
                case "psp_cbd" -> types.add(DementiaType.OTHER);
                case "" -> {
                }
                default -> throw new RowProblem("dementia_types: unknown \"" + t.trim() + "\"");
            }
        }
        if (types.contains(DementiaType.ALL) && types.size() > 1) {
            types = Set.of(DementiaType.ALL);
            mapping.add("Dementia types \"" + rawTypes + "\" listed as all types, which also shows it for each type.");
        }

        Ownership ownership = switch (r.get("ownership").toLowerCase(Locale.ROOT)) {
            case "" -> null;
            case "nonprofit" -> Ownership.NONPROFIT;
            case "government" -> Ownership.GOVERNMENT;
            case "for-profit" -> Ownership.FOR_PROFIT;
            default -> throw new RowProblem("ownership: unknown \"" + r.get("ownership") + "\"");
        };

        boolean national = switch (r.get("national").toLowerCase(Locale.ROOT)) {
            case "yes" -> true;
            case "no" -> false;
            default -> throw new RowProblem("national: must be yes or no, not \"" + r.get("national") + "\"");
        };

        Instant verifiedAt;
        try {
            LocalDate day = LocalDate.parse(r.get("verified_on"));
            if (day.isAfter(LocalDate.now(PILOT_ZONE))) {
                throw new RowProblem("verified_on: " + day + " is in the future");
            }
            verifiedAt = day.atStartOfDay(PILOT_ZONE).toInstant();
        } catch (DateTimeParseException e) {
            throw new RowProblem("verified_on: not a date (YYYY-MM-DD): \"" + r.get("verified_on") + "\"");
        }

        String phone = blankToNull(r.get("phone"));
        String address = blankToNull(r.get("address"));
        String county = blankToNull(r.get("county"));
        String addressLine = address;
        String city = null;
        String region = null;
        String postalCode = null;
        if (address != null) {
            Matcher m = ADDRESS.matcher(address);
            if (m.matches()) {
                addressLine = m.group(1).trim();
                city = m.group(2).trim();
                region = m.group(3);
                postalCode = m.group(4);
            } else {
                mapping.add("Address kept as one line: it isn't in \"street, city, ST 12345\" form.");
            }
        }

        Set<Format> formats = new LinkedHashSet<>();
        List<String> why = new ArrayList<>();
        if (phone != null) {
            formats.add(Format.PHONE);
            why.add("by phone (has a phone number)");
        }
        if (!national && address != null) {
            formats.add(Format.IN_PERSON);
            why.add("in person (has an address)");
        }
        if (ONLINE.matcher(name + " " + r.get("description_plain")).find()) {
            formats.add(Format.ONLINE);
            why.add("online (the description says online, video or virtual)");
        } else if (formats.isEmpty() && !r.get("url").isEmpty()) {
            formats.add(Format.ONLINE);
            why.add("online (only a website)");
        }
        if (formats.isEmpty()) {
            throw new RowProblem("no phone, address or website, so there is no way to take part");
        }
        mapping.add("How to take part was worked out from the row: " + String.join(", ", why) + ". Please check.");

        ResourceInput.Point location = null;
        if (!national && postalCode != null && places.containsKey(postalCode)) {
            location = places.get(postalCode).location();
            mapping.add("Map point is the middle of ZIP " + postalCode + ", not the street address.");
        }

        String summary = blankToNull(r.get("description_plain"));
        String cost = blankToNull(r.get("cost"));
        if (cost != null) {
            summary = summary == null ? "Cost: " + cost + "." : summary + " Cost: " + cost + ".";
        }

        ResourceInput input = new ResourceInput(type, name, summary, List.of(category), List.copyOf(types),
                List.copyOf(formats), null, national ? null : county, location, addressLine, city, region, postalCode,
                phone, blankToNull(r.get("url")), null, blankToNull(r.get("hours")), blankToNull(r.get("source_url")),
                ownership, blankToNull(r.get("disclosure")));
        if (national && county != null) {
            mapping.add("County \"" + county + "\" left off because the row is national.");
        }
        try {
            input = directory.validate(input);
        } catch (ApiException e) {
            throw new RowProblem(e.getReason());
        }

        StringBuilder note = new StringBuilder("From the seed list, marked ")
                .append(r.get("status").toLowerCase(Locale.ROOT)).append(", checked ").append(r.get("verified_on"))
                .append(" against the source page. ");
        mapping.forEach(s -> note.append(s).append(' '));
        String notes = blankToNull(r.get("notes"));
        if (notes != null) {
            note.append("Research notes: ").append(notes);
        }
        String text = note.toString().trim();
        if (text.length() > 1000) {
            text = text.substring(0, 999) + "…";
        }
        return new Candidate(sourceId(name), input, text, verifiedAt);
    }

    /** The row's id within the source: its name as a slug, so a renamed row is a new proposal. */
    static String sourceId(String name) {
        String slug = name.toLowerCase(Locale.ROOT).replace("'", "").replace("’", "")
                .replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        return slug.length() > 120 ? slug.substring(0, 120) : slug;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, Error.INVALID_SEED_FILE, message);
    }

    enum Error {
        INVALID_SEED_FILE
    }
}
