package com.alechilles.alecstamework.ui;

import com.alechilles.alecstamework.config.overrides.TwConfigAssetDescriptor;
import com.alechilles.alecstamework.config.overrides.TwConfigFamily;
import com.alechilles.alecstamework.config.overrides.TwConfigJsonUtil;
import com.alechilles.alecstamework.config.overrides.TwConfigSnapshot;
import com.alechilles.alecstamework.config.assets.TwBreedingConfig;
import com.alechilles.alecstamework.config.assets.TwGlobalConfig;
import com.alechilles.alecstamework.config.assets.TwNeedsConfig;
import com.alechilles.alecstamework.settings.TameworkSettingsOwnedField;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Field policy for the player/admin config editor.
 * Uses schema-derived descriptors and augments with effective JSON fallback shape.
 */
final class TwConfigEditorFieldPolicy {
    private static final String FIELD_PARENT = "Parent";
    private static final String DEFAULT_SECTION = "General";
    private static final int MAX_FALLBACK_DEPTH = 8;
    private static final Set<String> BREEDING_TIMER_BASIS_PATHS = Set.of(
            "timing.basis",
            "passivebreeding.basis"
    );
    private static final Set<String> BREEDING_ROLE_COMPATIBILITY_PATHS = Set.of("pairing.rolecompatibility");
    private static final Set<String> BREEDING_ROLE_INHERITANCE_MODE_PATHS = Set.of(
            "offspringlifecycle.roleinheritance.mode"
    );
    private static final Set<String> NEEDS_TIMER_BASIS_PATHS = Set.of("timing.basis");
    private static final Set<String> NEEDS_TICK_POLICY_MODE_PATHS = Set.of("tickpolicy.mode");
    private static final Set<String> NEEDS_DAMAGE_MODEL_PATHS = Set.of("damage.model");
    private static final Set<String> NEEDS_DUAL_NEED_RULE_PATHS = Set.of("damage.dualneedrule");
    private static final Set<String> GLOBAL_PER_PLAYER_SCOPE_PATHS = Set.of("population.perplayerlimitscope");
    private static final Set<String> SPAWNER_TOOLTIP_MODE_PATHS = Set.of("tooltipmode");

    private TwConfigEditorFieldPolicy() {
    }

    static boolean isAssetEditable(@Nullable TwConfigAssetDescriptor descriptor) {
        return descriptor != null && descriptor.knownType() && descriptor.editable();
    }

    @Nonnull
    static List<EditorFieldSpec> fieldsFor(@Nullable TwConfigAssetDescriptor descriptor,
                                           @Nullable TwConfigSnapshot snapshot,
                                           @Nullable JsonObject effectiveJson) {
        if (descriptor == null) {
            return List.of();
        }
        List<EditorFieldSpec> schemaFields = expandListEntries(TwConfigSchemaAdapter.fieldsFor(descriptor), effectiveJson);
        List<EditorFieldSpec> fallbackFields = buildFallbackFieldsFromJson(effectiveJson);
        List<EditorFieldSpec> resolved;
        if (schemaFields.isEmpty()) {
            resolved = fallbackFields;
        } else if (fallbackFields.isEmpty()) {
            resolved = schemaFields;
        } else {
            resolved = mergeSchemaAndFallbackFields(schemaFields, fallbackFields);
        }
        return applyKnownOptionInference(descriptor.family(), filterHiddenFields(descriptor.family(), resolved));
    }

    /** Turns each schema field inside a list into one field per entry that the config currently has. */
    @Nonnull
    private static List<EditorFieldSpec> expandListEntries(@Nonnull List<EditorFieldSpec> schemaFields,
                                                           @Nullable JsonObject effectiveJson) {
        ArrayList<EditorFieldSpec> out = new ArrayList<>(schemaFields.size());
        for (EditorFieldSpec field : schemaFields) {
            expandListEntries(field, effectiveJson, out);
        }
        return List.copyOf(out);
    }

    private static void expandListEntries(@Nonnull EditorFieldSpec field,
                                          @Nullable JsonObject effectiveJson,
                                          @Nonnull List<EditorFieldSpec> out) {
        int marker = field.path().indexOf(TwConfigSchemaAdapter.LIST_ENTRY);
        if (marker < 0) {
            out.add(field);
            return;
        }
        String listPath = field.path().substring(0, marker);
        String rest = field.path().substring(marker + TwConfigSchemaAdapter.LIST_ENTRY.length());
        JsonElement list = TwConfigJsonUtil.getPath(effectiveJson, listPath);
        if (list == null || !list.isJsonArray()) {
            return;
        }
        for (int i = 0; i < list.getAsJsonArray().size(); i++) {
            if (!list.getAsJsonArray().get(i).isJsonObject()) {
                continue;
            }
            String path = listPath + "[" + i + "]" + rest;
            expandListEntries(new EditorFieldSpec(
                    path.toLowerCase(Locale.ROOT),
                    field.label(),
                    path,
                    field.section(),
                    field.type(),
                    field.editable(),
                    field.handoffOnly(),
                    field.parentSelector(),
                    field.options(),
                    field.tooltip(),
                    field.depth()
            ), effectiveJson, out);
        }
    }

    @Nonnull
    static List<String> optionsFor(@Nonnull EditorFieldSpec field,
                                   @Nonnull TwConfigAssetDescriptor descriptor,
                                   @Nullable TwConfigSnapshot snapshot) {
        if (field.parentSelector()) {
            return resolveParentOptions(descriptor, snapshot);
        }
        return field.options();
    }

    @Nullable
    static EditorFieldSpec findField(@Nonnull List<EditorFieldSpec> fields, @Nullable String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        for (EditorFieldSpec field : fields) {
            if (field.id().equalsIgnoreCase(id.trim())) {
                return field;
            }
        }
        return null;
    }

    @Nonnull
    private static List<String> resolveParentOptions(@Nonnull TwConfigAssetDescriptor descriptor,
                                                     @Nullable TwConfigSnapshot snapshot) {
        if (snapshot == null) {
            return List.of();
        }
        ArrayList<String> out = new ArrayList<>();
        for (TwConfigAssetDescriptor candidate : snapshot.getDescriptors()) {
            if (candidate == null || !candidate.knownType()) {
                continue;
            }
            if (!candidate.familyKey().equalsIgnoreCase(descriptor.familyKey())) {
                continue;
            }
            if (candidate.assetId().equalsIgnoreCase(descriptor.assetId())) {
                continue;
            }
            out.add(candidate.assetId());
        }
        out.sort(String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    @Nonnull
    private static List<EditorFieldSpec> buildFallbackFieldsFromJson(@Nullable JsonObject effectiveJson) {
        if (effectiveJson == null || effectiveJson.entrySet().isEmpty()) {
            return List.of();
        }
        ArrayList<EditorFieldSpec> out = new ArrayList<>();
        collectFallbackFields(effectiveJson, "", 0, out);
        boolean hasParent = out.stream().anyMatch(field -> FIELD_PARENT.equalsIgnoreCase(field.path()));
        if (!hasParent) {
            out.add(0, parentField(0));
        }
        return List.copyOf(out);
    }

    @Nonnull
    private static List<EditorFieldSpec> mergeSchemaAndFallbackFields(@Nonnull List<EditorFieldSpec> schemaFields,
                                                                       @Nonnull List<EditorFieldSpec> fallbackFields) {
        LinkedHashSet<String> fallbackPaths = new LinkedHashSet<>();
        for (EditorFieldSpec fallback : fallbackFields) {
            String path = normalizePath(fallback.path());
            if (!path.isBlank()) {
                fallbackPaths.add(path);
            }
        }

        LinkedHashMap<String, EditorFieldSpec> merged = new LinkedHashMap<>();
        for (EditorFieldSpec schema : schemaFields) {
            String path = normalizePath(schema.path());
            if (path.isBlank()) {
                continue;
            }
            if (shouldSuppressSchemaGroupRow(schema, path, fallbackPaths)) {
                continue;
            }
            merged.putIfAbsent(path, schema);
        }
        for (EditorFieldSpec fallback : fallbackFields) {
            String path = normalizePath(fallback.path());
            if (path.isBlank()) {
                continue;
            }
            merged.putIfAbsent(path, fallback);
        }

        ArrayList<EditorFieldSpec> ordered = new ArrayList<>();
        EditorFieldSpec parent = merged.remove(FIELD_PARENT.toLowerCase(Locale.ROOT));
        if (parent != null) {
            ordered.add(parent);
        }
        ordered.addAll(merged.values());
        return List.copyOf(ordered);
    }

    @Nonnull
    private static List<EditorFieldSpec> applyKnownOptionInference(@Nonnull TwConfigFamily family,
                                                                   @Nonnull List<EditorFieldSpec> fields) {
        if (fields.isEmpty()) {
            return fields;
        }
        ArrayList<EditorFieldSpec> out = new ArrayList<>(fields.size());
        boolean changed = false;
        for (EditorFieldSpec field : fields) {
            if (field == null || field.handoffOnly()) {
                out.add(field);
                continue;
            }
            List<String> inferredOptions = inferKnownOptions(family, field.path());
            if (inferredOptions.isEmpty()) {
                out.add(field);
                continue;
            }
            boolean canUpgradeToOption = field.type() == EditorFieldType.STRING
                    || (field.type() == EditorFieldType.OPTION && field.options().isEmpty());
            if (!canUpgradeToOption) {
                out.add(field);
                continue;
            }
            changed = true;
            out.add(new EditorFieldSpec(
                    field.id(),
                    field.label(),
                    field.path(),
                    field.section(),
                    EditorFieldType.OPTION,
                    field.editable(),
                    false,
                    field.parentSelector(),
                    inferredOptions,
                    field.tooltip(),
                    field.depth()
            ));
        }
        return changed ? List.copyOf(out) : fields;
    }

    @Nonnull
    private static List<String> inferKnownOptions(@Nonnull TwConfigFamily family, @Nullable String path) {
        String normalized = normalizePath(path);
        if (normalized.isBlank()) {
            return List.of();
        }
        return switch (family) {
            case BREEDING -> BREEDING_TIMER_BASIS_PATHS.contains(normalized)
                    ? enumValues(TwBreedingConfig.TimerBasis.values(), TwBreedingConfig.TimerBasis::toConfigValue)
                    : breedingRoleCompatibilityPath(normalized)
                            ? enumValues(TwBreedingConfig.RoleCompatibility.values(), TwBreedingConfig.RoleCompatibility::toConfigValue)
                            : breedingRoleInheritanceModePath(normalized)
                                    ? enumValues(TwBreedingConfig.RoleInheritanceMode.values(), TwBreedingConfig.RoleInheritanceMode::toConfigValue)
                                    : List.of();
            case LEVELING, TALENT, MANAGED_ACTIVITY -> List.of();
            case NEEDS -> {
                if (NEEDS_TIMER_BASIS_PATHS.contains(normalized)) {
                    yield enumValues(TwNeedsConfig.TimerBasis.values(), TwNeedsConfig.TimerBasis::toConfigValue);
                }
                if (NEEDS_TICK_POLICY_MODE_PATHS.contains(normalized)) {
                    yield enumValues(TwNeedsConfig.TickPolicyMode.values(), TwNeedsConfig.TickPolicyMode::toConfigValue);
                }
                if (NEEDS_DAMAGE_MODEL_PATHS.contains(normalized)) {
                    yield enumValues(TwNeedsConfig.DamageModel.values(), TwNeedsConfig.DamageModel::toConfigValue);
                }
                if (NEEDS_DUAL_NEED_RULE_PATHS.contains(normalized)) {
                    yield enumValues(TwNeedsConfig.DualNeedRule.values(), TwNeedsConfig.DualNeedRule::toConfigValue);
                }
                yield List.of();
            }
            case GLOBAL -> GLOBAL_PER_PLAYER_SCOPE_PATHS.contains(normalized)
                    ? enumValues(TwGlobalConfig.PerPlayerLimitScope.values(), TwGlobalConfig.PerPlayerLimitScope::configValue)
                    : List.of();
            case SPAWNER -> SPAWNER_TOOLTIP_MODE_PATHS.contains(normalized)
                    ? List.of("Additive", "Replace")
                    : List.of();
            default -> List.of();
        };
    }

    @Nonnull
    private static <T> List<String> enumValues(@Nonnull T[] values, @Nonnull java.util.function.Function<T, String> mapper) {
        ArrayList<String> out = new ArrayList<>(values.length);
        for (T value : values) {
            if (value == null) {
                continue;
            }
            String mapped = mapper.apply(value);
            if (mapped != null && !mapped.isBlank()) {
                out.add(mapped);
            }
        }
        return List.copyOf(out);
    }

    @Nonnull
    private static List<EditorFieldSpec> filterHiddenFields(@Nonnull TwConfigFamily family,
                                                            @Nonnull List<EditorFieldSpec> fields) {
        if (fields.isEmpty()) {
            return fields;
        }
        ArrayList<EditorFieldSpec> out = new ArrayList<>(fields.size());
        boolean changed = false;
        for (EditorFieldSpec field : fields) {
            if (field == null || hiddenFieldPath(family, field.path())) {
                changed = true;
                continue;
            }
            out.add(field);
        }
        return changed ? List.copyOf(out) : fields;
    }

    private static boolean hiddenFieldPath(@Nonnull TwConfigFamily family, @Nullable String path) {
        return TameworkSettingsOwnedField.isSettingsOwned(family, path)
                || (family == TwConfigFamily.BREEDING && hiddenBreedingFieldPath(path));
    }

    private static boolean hiddenBreedingFieldPath(@Nullable String path) {
        String normalized = normalizePath(path);
        return normalized.equals("pairing.requiresameroleid")
                || (normalized.startsWith("roleoverrides.")
                && normalized.endsWith(".pairing.requiresameroleid"));
    }

    private static boolean breedingRoleCompatibilityPath(@Nonnull String normalizedPath) {
        return BREEDING_ROLE_COMPATIBILITY_PATHS.contains(normalizedPath)
                || (normalizedPath.startsWith("roleoverrides.")
                && normalizedPath.endsWith(".pairing.rolecompatibility"));
    }

    private static boolean breedingRoleInheritanceModePath(@Nonnull String normalizedPath) {
        return BREEDING_ROLE_INHERITANCE_MODE_PATHS.contains(normalizedPath)
                || (normalizedPath.startsWith("roleoverrides.")
                && normalizedPath.endsWith(".offspringlifecycle.roleinheritance.mode"));
    }

    private static boolean shouldSuppressSchemaGroupRow(@Nonnull EditorFieldSpec schemaField,
                                                        @Nonnull String normalizedPath,
                                                        @Nonnull Set<String> fallbackPaths) {
        if (!schemaField.handoffOnly() && schemaField.type() != EditorFieldType.HANDOFF) {
            return false;
        }
        String childPrefix = normalizedPath + ".";
        for (String fallbackPath : fallbackPaths) {
            if (fallbackPath.startsWith(childPrefix)) {
                return true;
            }
        }
        return false;
    }

    @Nonnull
    private static String normalizePath(@Nullable String value) {
        if (value == null) {
            return "";
        }
        return value.trim().toLowerCase(Locale.ROOT);
    }

    private static void collectFallbackFields(@Nonnull JsonObject object,
                                              @Nonnull String prefix,
                                              int depth,
                                              @Nonnull List<EditorFieldSpec> out) {
        if (depth > MAX_FALLBACK_DEPTH) {
            return;
        }
        for (String key : object.keySet()) {
            if (key == null || key.isBlank() || key.startsWith("$")) {
                continue;
            }
            String path = prefix.isBlank() ? key : (prefix + "." + key);
            JsonElement value = object.get(key);

            if (FIELD_PARENT.equalsIgnoreCase(path)) {
                out.add(parentField(depth));
                continue;
            }

            if (value == null || value.isJsonNull()) {
                out.add(new EditorFieldSpec(
                        path.toLowerCase(Locale.ROOT),
                        key,
                        path,
                        sectionForPath(path),
                        EditorFieldType.STRING,
                        true,
                        false,
                        false,
                        List.of(),
                        "",
                        depth
                ));
                continue;
            }

            if (value.isJsonObject()) {
                JsonObject child = value.getAsJsonObject();
                if (child.entrySet().isEmpty()) {
                    out.add(new EditorFieldSpec(
                            path.toLowerCase(Locale.ROOT),
                            key,
                            path,
                            sectionForPath(path),
                            EditorFieldType.HANDOFF,
                            false,
                            true,
                            false,
                            List.of(),
                            "",
                            depth
                    ));
                    continue;
                }
                collectFallbackFields(child, path, depth + 1, out);
                continue;
            }

            if (value.isJsonArray()) {
                JsonArray array = value.getAsJsonArray();
                if (isStringArray(array)) {
                    out.add(new EditorFieldSpec(
                            path.toLowerCase(Locale.ROOT),
                            key,
                            path,
                            sectionForPath(path),
                            EditorFieldType.STRING_LIST,
                            true,
                            false,
                            false,
                            List.of(),
                            "",
                            depth
                    ));
                    continue;
                }

                out.add(new EditorFieldSpec(
                        path.toLowerCase(Locale.ROOT),
                        key,
                        path,
                        sectionForPath(path),
                        EditorFieldType.HANDOFF,
                        false,
                        true,
                        false,
                        List.of(),
                        "",
                        depth
                ));
                for (int i = 0; i < array.size(); i++) {
                    if (array.get(i).isJsonObject()) {
                        collectFallbackFields(array.get(i).getAsJsonObject(), path + "[" + i + "]", depth + 1, out);
                    }
                }
                continue;
            }

            if (value.isJsonPrimitive()) {
                EditorFieldType type;
                if (value.getAsJsonPrimitive().isBoolean()) {
                    type = EditorFieldType.BOOLEAN;
                } else if (value.getAsJsonPrimitive().isNumber()) {
                    String raw = value.getAsJsonPrimitive().getAsString();
                    type = raw != null && raw.matches("^-?\\d+$")
                            ? EditorFieldType.INTEGER
                            : EditorFieldType.DOUBLE;
                } else {
                    type = EditorFieldType.STRING;
                }
                out.add(new EditorFieldSpec(
                        path.toLowerCase(Locale.ROOT),
                        key,
                        path,
                        sectionForPath(path),
                        type,
                        true,
                        false,
                        false,
                        List.of(),
                        "",
                        depth
                ));
                continue;
            }

            out.add(new EditorFieldSpec(
                    path.toLowerCase(Locale.ROOT),
                    key,
                    path,
                    sectionForPath(path),
                    EditorFieldType.HANDOFF,
                    false,
                    true,
                    false,
                    List.of(),
                    "",
                    depth
            ));
        }
    }

    private static boolean isStringArray(@Nonnull JsonArray array) {
        for (JsonElement element : array) {
            if (element == null || element.isJsonNull()) {
                continue;
            }
            if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
                return false;
            }
        }
        return true;
    }

    @Nonnull
    private static String sectionForPath(@Nonnull String path) {
        int dot = path.indexOf('.');
        return dot < 0 ? DEFAULT_SECTION : path.substring(0, dot);
    }

    enum EditorFieldType {
        STRING,
        INTEGER,
        DOUBLE,
        BOOLEAN,
        OPTION,
        STRING_LIST,
        HANDOFF
    }

    record EditorFieldSpec(
            @Nonnull String id,
            @Nonnull String label,
            @Nonnull String path,
            @Nonnull String section,
            @Nonnull EditorFieldType type,
            boolean editable,
            boolean handoffOnly,
            boolean parentSelector,
            @Nonnull List<String> options,
            @Nonnull String tooltip,
            int depth
    ) {
        boolean usesOptions() {
            return type == EditorFieldType.BOOLEAN
                    || type == EditorFieldType.OPTION
                    || parentSelector;
        }

        boolean usesTextInput() {
            return type == EditorFieldType.STRING
                    || type == EditorFieldType.INTEGER
                    || type == EditorFieldType.DOUBLE;
        }

        boolean usesTokenEditor() {
            return type == EditorFieldType.STRING_LIST;
        }

        boolean isEditableValue() {
            return editable && !handoffOnly && type != EditorFieldType.HANDOFF;
        }
    }

    @Nonnull
    static EditorFieldSpec parentField(int depth) {
        return new EditorFieldSpec(
                FIELD_PARENT.toLowerCase(Locale.ROOT),
                FIELD_PARENT,
                FIELD_PARENT,
                DEFAULT_SECTION,
                EditorFieldType.OPTION,
                true,
                false,
                true,
                List.of(),
                "",
                depth
        );
    }
}
