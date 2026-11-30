package com.dementiahelper.directory;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * A listing as an admin, a reviewer or a source describes it: everything about it except where it came from and its
 * review state. The same shape is used to create a listing, edit one and propose a change to one.
 *
 * @param categories    category codes from the {@code category} table; at least one
 * @param dementiaTypes null or empty means {@code [ALL]}; ALL can't be combined with a specific type
 * @param market        null for national phone and online listings; defaults to the pilot market for in-person ones
 * @param county        only with a market
 * @param ownership     null until someone has checked who runs it
 * @param disclosure    shown with the listing, e.g. how a placement service is paid
 */
public record ResourceInput(
        @NotNull ResourceType type,
        @NotBlank @Size(max = 200) String name,
        @Size(max = 2000) String summary,
        @NotEmpty List<@NotBlank String> categories,
        List<@NotNull DementiaType> dementiaTypes,
        @NotEmpty List<@NotNull Format> formats,
        @Size(max = 60) @Pattern(regexp = "^[a-z0-9-]+$") String market,
        @Size(max = 60) String county,
        @Valid Point location,
        @Size(max = 200) String addressLine,
        @Size(max = 100) String city,
        @Size(max = 50) String region,
        @Size(max = 20) String postalCode,
        @Size(max = 40) String phone,
        @Size(max = 500) @Pattern(regexp = WEB_ADDRESS, message = "must start with http:// or https://") String website,
        @Size(max = 200) @Email String email,
        @Size(max = 500) String hours,
        @Size(max = 500) @Pattern(regexp = WEB_ADDRESS, message = "must start with http:// or https://") String sourceUrl,
        Ownership ownership,
        @Size(max = 1000) String disclosure) {

    /** Links are shown to families as tappable links, so only web addresses: never javascript: or data: URLs. */
    static final String WEB_ADDRESS = "(?i)^https?://\\S+$";

    /** Where an in-person listing is. */
    public record Point(
            @DecimalMin("-90") @DecimalMax("90") double latitude,
            @DecimalMin("-180") @DecimalMax("180") double longitude) {
    }
}
