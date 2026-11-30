package com.dementiahelper;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** The production edge (deploy/Caddyfile), stack and images. Read as text: Caddy and Compose aren't run here. */
class DeployConfigTest {

    /** Tests run in backend/app. */
    private static final Path REPO = Path.of("../..");

    @Test
    void theSiteSendsAContentSecurityPolicy() throws Exception {
        // The admin app keeps its Auth0 refresh tokens in localStorage, so injected script would take over the
        // account. The policy allows our own scripts only, and nothing third-party loads: no trackers (CLAUDE.md).
        String caddy = caddyfile();
        Matcher csp = Pattern.compile("Content-Security-Policy \"([^\"]+)\"").matcher(caddy);
        assertThat(csp.find()).as("a Content-Security-Policy header").isTrue();
        String policy = csp.group(1);
        assertThat(policy).contains("default-src 'self'", "script-src 'self'", "object-src 'none'", "base-uri 'self'",
                "frame-ancestors 'none'", "form-action 'self'");
        assertThat(policy).doesNotContain("unsafe-eval");
        assertThat(directive(policy, "script-src")).doesNotContain("unsafe-inline", "*", "data:");
        assertThat(directive(policy, "img-src")).isEqualTo("img-src 'self' data:");
        assertThat(directive(policy, "connect-src")).isEqualTo("connect-src 'self' https://{$AUTH0_DOMAIN}");
        assertThat(caddy).contains("Strict-Transport-Security", "X-Content-Type-Options nosniff",
                "Referrer-Policy strict-origin-when-cross-origin", "geolocation=()");
    }

    @Test
    void onlyHealthIsReachableFromActuator() throws Exception {
        assertThat(caddyfile()).contains("handle /actuator/health {").contains("handle /actuator/* {\n\t\trespond 404");
    }

    @Test
    void theApiTakesNoHugeBodies() throws Exception {
        // Nothing the API takes is large. A 1 GB JSON string would end the JVM (-XX:+ExitOnOutOfMemoryError).
        assertThat(caddyfile()).contains("handle /api/* {\n\t\trequest_body {\n\t\t\tmax_size 1MB\n\t\t}");
    }

    @Test
    void theBackendAndBackupRunnerRunWithoutPrivileges() throws Exception {
        String compose = composeProd();
        String backend = compose.substring(compose.indexOf("\n  backend:"), compose.indexOf("\n  caddy:"));
        String backup = compose.substring(compose.indexOf("\n  backup:"), compose.indexOf("\nvolumes:"));
        for (String service : new String[] {backend, backup}) {
            assertThat(service).contains("security_opt: [no-new-privileges:true]", "cap_drop: [ALL]", "mem_limit:");
        }
        assertThat(backend).contains("read_only: true", "- /tmp");
    }

    @Test
    void adminNeedsMfaUnlessSomeoneTurnsItOff() throws Exception {
        assertThat(composeProd()).contains(
                "DEMENTIAHELPER_SECURITY_REQUIRE_ADMIN_MFA: ${DEMENTIAHELPER_SECURITY_REQUIRE_ADMIN_MFA:-true}");
    }

    @Test
    void theCaddyContainerGetsTheHostsThePolicyNames() throws Exception {
        String compose = composeProd();
        String caddy = compose.substring(compose.indexOf("\n  caddy:"), compose.indexOf("\n  backup:"));
        assertThat(caddy).contains("AUTH0_DOMAIN:");
    }

    @Test
    void nothingRunsAsRoot() throws Exception {
        // Caddy is the process facing the internet.
        for (String path : new String[] {"backend/Dockerfile", "web/Dockerfile", "deploy/backup/Dockerfile"}) {
            String dockerfile = Files.readString(REPO.resolve(path));
            String runtime = dockerfile.substring(dockerfile.lastIndexOf("FROM "));
            assertThat(runtime).as(path).containsPattern("(?m)^USER (?!root|0\\b)\\w+");
        }
        String compose = composeProd();
        String caddy = compose.substring(compose.indexOf("\n  caddy:"), compose.indexOf("\n  backup:"));
        assertThat(caddy).contains("cap_drop: [ALL]", "cap_add: [NET_BIND_SERVICE]").doesNotContain("user: root");
    }

    @Test
    void backupsAreAlwaysEncrypted() throws Exception {
        // backup.sh refuses to write without an age public key; the private key is never on the server.
        String backup = Files.readString(REPO.resolve("deploy/backup/backup.sh"));
        assertThat(backup).contains("source \"$(dirname \"$0\")/age-recipients.sh\"", "age -e \"${age_args[@]}\"",
                "rm -f \"$work/dementiahelper.dump\"");
    }

    private static String caddyfile() throws Exception {
        return Files.readString(REPO.resolve("deploy/Caddyfile"));
    }

    private static String composeProd() throws Exception {
        return Files.readString(REPO.resolve("deploy/compose.prod.yml"));
    }

    private static String directive(String policy, String name) {
        for (String d : policy.split(";")) {
            if (d.strip().startsWith(name + " ")) {
                return d.strip();
            }
        }
        return "";
    }
}
