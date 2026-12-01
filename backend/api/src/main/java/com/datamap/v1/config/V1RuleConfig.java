package com.datamap.v1.config;

import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Loads and validates v1 YAML rules at application startup and computes a deterministic ruleset_version hash.
 */
@Component
public class V1RuleConfig {

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Limits(
        int maxFiles,
        long maxFileBytes,
        int maxRows,
        int maxColumns,
        List<String> allowedExtensions,
        int sessionTtlMinutes,
        int maxPurposeChars,
        int maxReplayFacts
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record RecipientType(String id, String preset) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Preset(String id, int k) {}

    private final Limits limits;
    private final int smallGroupLimit;
    private final boolean showQuasiIdentifierValues;
    private final List<RecipientType> recipientTypes;
    private final List<Preset> presets;
    private final List<String> quasiIdentifierHints;
    private final List<String> nonQuasiIdentifierTraps;
    private final String rulesetVersion;

    public V1RuleConfig() {
        this(null);
    }

    @Autowired
    @SuppressWarnings("unchecked")
    public V1RuleConfig(@Value("${datamap.privacy.show-quasi-identifier-values:#{null}}") Boolean showQiOverride) {
        try {
            ClassPathResource resource = new ClassPathResource("rules/datamap-rules.yaml");
            byte[] rawBytes;
            try (InputStream is = resource.getInputStream()) {
                rawBytes = is.readAllBytes();
            }
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            String hex = HexFormat.of().formatHex(md.digest(rawBytes));
            this.rulesetVersion = "sha256:" + hex.substring(0, 12);

            Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
            Map<String, Object> root = yaml.load(new String(rawBytes, StandardCharsets.UTF_8));
            Map<String, Object> lim = (Map<String, Object>) root.get("limits");
            this.limits = new Limits(
                ((Number) lim.get("max_files")).intValue(),
                ((Number) lim.get("max_file_bytes")).longValue(),
                ((Number) lim.get("max_rows")).intValue(),
                ((Number) lim.get("max_columns")).intValue(),
                ((List<String>) lim.get("allowed_extensions")).stream().map(String::valueOf).toList(),
                ((Number) lim.get("session_ttl_minutes")).intValue(),
                ((Number) lim.get("max_purpose_chars")).intValue(),
                ((Number) lim.get("max_replay_facts")).intValue()
            );
            this.smallGroupLimit = ((Number) root.get("small_group_limit")).intValue();
            this.showQuasiIdentifierValues = showQiOverride != null
                ? showQiOverride
                : Boolean.TRUE.equals(root.get("show_quasi_identifier_values"));
            this.recipientTypes = ((List<Map<String, Object>>) root.get("recipient_types")).stream()
                .map(m -> new RecipientType(String.valueOf(m.get("id")), String.valueOf(m.get("preset"))))
                .toList();
            this.presets = ((List<Map<String, Object>>) root.get("presets")).stream()
                .map(m -> new Preset(String.valueOf(m.get("id")), ((Number) m.get("k")).intValue()))
                .toList();
            this.quasiIdentifierHints = ((List<String>) root.get("quasi_identifier_hints")).stream()
                .map(String::toLowerCase).toList();
            this.nonQuasiIdentifierTraps = ((List<String>) root.get("non_quasi_identifier_traps")).stream()
                .map(String::toLowerCase).toList();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load rules/datamap-rules.yaml", e);
        }
    }

    public Limits getLimits() {
        return limits;
    }

    public int getSmallGroupLimit() {
        return smallGroupLimit;
    }

    public boolean isShowQuasiIdentifierValues() {
        return showQuasiIdentifierValues;
    }

    public List<RecipientType> getRecipientTypes() {
        return recipientTypes;
    }

    public List<Preset> getPresets() {
        return presets;
    }

    public List<String> getQuasiIdentifierHints() {
        return quasiIdentifierHints;
    }

    public List<String> getNonQuasiIdentifierTraps() {
        return nonQuasiIdentifierTraps;
    }

    public String getRulesetVersion() {
        return rulesetVersion;
    }

    public Optional<RecipientType> findRecipientType(String id) {
        return recipientTypes.stream().filter(r -> r.id().equals(id)).findFirst();
    }

    public Optional<Preset> findPreset(String id) {
        return presets.stream().filter(p -> p.id().equals(id)).findFirst();
    }
}
