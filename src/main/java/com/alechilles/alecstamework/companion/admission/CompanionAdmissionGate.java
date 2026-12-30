package com.alechilles.alecstamework.companion.admission;

import com.alechilles.alecstamework.companion.index.CompanionIndex;
import com.alechilles.alecstamework.companion.index.CompanionLocation;
import com.alechilles.alecstamework.companion.index.CompanionRecord;
import com.alechilles.alecstamework.companion.population.group.PopulationGroupPolicy;
import com.alechilles.alecstamework.config.assets.TwGlobalConfig;
import com.alechilles.alecstamework.config.population.PopulationGroupConfigIndex;
import com.alechilles.alecstamework.settings.TameworkRuntimeSettings;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * The single population-cap authority (spec 8.10): checks a record change against the owner's
 * records in the companion index and the current config. Callers hold the index lock, so the
 * count and the change they guard are one step. The rules are resolved on each call from
 * in-memory config, so a reload applies to the next change.
 *
 * <p>The asynchronous flows ask the admission provider themselves and call {@link #deny} with its
 * answer. {@link #admit}, {@link #refuse}, {@link #precheckDenial} and {@link #denyBatch} ask it
 * inline through {@link ProviderAdmission#decide}; providers answer synchronously from memory.</p>
 */
public final class CompanionAdmissionGate {
    /** Message key of a refused group limit. */
    public static final String GROUP_LIMIT_MESSAGE_KEY = "tamework.ui.population.groupLimit";

    private final Supplier<CompanionAdmission.Rules> rules;
    private final ProviderAdmission providers;
    /** The records an owner's limits count: the index's, or the network's (see {@link #useOwnerRecords}). */
    private volatile Function<UUID, List<CompanionRecord>> recordsOf;
    /** Whether owned companions may come out in a world (see {@link #useDeployRule}); everywhere by default. */
    private volatile Predicate<String> deployRule = world -> true;
    /** Whether an owner is on this server (see {@link #useOwnerHere}); always, without a network. */
    private volatile Predicate<UUID> ownerHere = owner -> true;

    /**
     * {@code groups} returns the current population-group config; null is read as no groups.
     * {@code providers} asks a managed role's admission provider; null means no role is managed
     * ({@link ProviderAdmission#none()}).
     */
    public CompanionAdmissionGate(@Nonnull CompanionIndex index, @Nonnull Supplier<PopulationGroupConfigIndex> groups,
                                  @Nullable ProviderAdmission providers) {
        Objects.requireNonNull(groups, "groups");
        this.recordsOf = Objects.requireNonNull(index, "index")::fileRecords;
        this.rules = () -> configuredRules(groups.get());
        this.providers = providers == null ? ProviderAdmission.none() : providers;
    }

    private CompanionAdmissionGate(Supplier<CompanionAdmission.Rules> rules, CompanionIndex index,
                                   @Nullable ProviderAdmission providers) {
        this.recordsOf = Objects.requireNonNull(index, "index")::fileRecords;
        this.rules = Objects.requireNonNull(rules, "rules");
        this.providers = providers == null ? ProviderAdmission.none() : providers;
    }

    /**
     * Server networks: count each owner's limits over {@code ownerRecords} instead of the index alone,
     * so companions other servers hold count too. It must be lock-free and include every record the
     * index files under the owner.
     */
    public void useOwnerRecords(@Nonnull Function<UUID, List<CompanionRecord>> ownerRecords) {
        recordsOf = Objects.requireNonNull(ownerRecords, "ownerRecords");
    }

    /**
     * Where owned companions may come out: {@code worldAllowed} answers for a world name (the
     * server's {@code DeployPlaces} rule). A change that puts an owned companion out (LIVE) in a world
     * it was not already out in is refused with {@link CompanionAdmission.Refusal#DEPLOY_BLOCKED} where
     * the answer is false. It must be lock-free and do no I/O: the gate calls it under the index lock.
     */
    public void useDeployRule(@Nonnull Predicate<String> worldAllowed) {
        deployRule = Objects.requireNonNull(worldAllowed, "worldAllowed");
    }

    /**
     * Server networks: {@code here} answers whether an owner is on this server. Another server's
     * companions are counted as they were when the owner joined here (see {@link #useOwnerRecords}),
     * so that view is exact only while every change that adds to the owner's limits happens on the
     * server the owner is on. A change that {@link CompanionAdmission#addsToOwner adds} to a limited
     * owner who is elsewhere is refused with {@link CompanionAdmission.Refusal#OWNER_AWAY}. It must be
     * lock-free and do no I/O: the gate calls it under the index lock.
     */
    public void useOwnerHere(@Nonnull Predicate<UUID> here) {
        ownerHere = Objects.requireNonNull(here, "here");
    }

    /**
     * True when a change for {@code owner} that adds a companion of {@code roleId} would be refused
     * because the owner is not on this server and something limits that companion. Callers that can
     * wait for the owner, such as breeding, ask this before they start. Lock-free.
     */
    public boolean ownerAway(@Nonnull UUID owner, @Nonnull String roleId) {
        return !ownerHere.test(owner) && limited(rules.get(), roleId);
    }

    /** The refusal of a change that adds to a limited owner who is not on this server, or null. */
    @Nullable
    private Denial awayDenial(@Nullable CompanionRecord before, @Nonnull CompanionRecord after,
                              @Nonnull CompanionAdmission.Rules current) {
        UUID owner = after.ownerUuid();
        if (owner == null || ownerHere.test(owner) || !CompanionAdmission.addsToOwner(before, after)
                || !limited(current, after.roleId())) {
            return null;
        }
        return Denial.of(CompanionAdmission.Refusal.OWNER_AWAY);
    }

    /** True when a built-in limit, a population-group limit or an admission provider counts {@code roleId}. */
    private boolean limited(CompanionAdmission.Rules current, String roleId) {
        if (current.ownedLimit() > 0 || current.deployedLimit() > 0 || providers.manages(roleId)) {
            return true;
        }
        for (PopulationGroupPolicy group : current.groupsForRole().apply(roleId)) {
            if (group.maxOwnedPerOwner() > 0 || group.maxActivePerOwner() > 0) {
                return true;
            }
        }
        return false;
    }

    /** The deploy-rule refusal of the change, or null: only an owned record coming out in a new world is checked. */
    @Nullable
    private Denial deployDenial(@Nullable CompanionRecord before, @Nonnull CompanionRecord after) {
        if (after.ownerUuid() == null || !after.isDeployed()) {
            return null;
        }
        String world = after.location().world();
        if (before != null && before.isDeployed() && Objects.equals(before.location().world(), world)) {
            return null;
        }
        return deployRule.test(world) ? null : Denial.of(CompanionAdmission.Refusal.DEPLOY_BLOCKED);
    }

    /** A gate with fixed rules instead of the configured ones; {@code rules} is read on each check. */
    @Nonnull
    static CompanionAdmissionGate withRules(@Nonnull CompanionIndex index,
                                            @Nonnull Supplier<CompanionAdmission.Rules> rules) {
        return new CompanionAdmissionGate(rules, index, null);
    }

    /** As {@link #withRules(CompanionIndex, Supplier)}, with admission providers. */
    @Nonnull
    static CompanionAdmissionGate withRules(@Nonnull CompanionIndex index,
                                            @Nonnull Supplier<CompanionAdmission.Rules> rules,
                                            @Nonnull ProviderAdmission providers) {
        return new CompanionAdmissionGate(rules, index, providers);
    }

    /**
     * The answer of a synchronous check. Admitted: {@code denial} is null and {@code record} is
     * the record to store, which carries the provider's claims when a provider allowed it.
     * Refused: {@code record} is the unchanged candidate.
     */
    public record Admission(@Nullable Denial denial, @Nonnull CompanionRecord record) {
        public boolean admitted() {
            return denial == null;
        }

        /** The refusal alone, or null when admitted. */
        @Nullable
        public CompanionAdmission.Refusal refusal() {
            return denial == null ? null : denial.refusal();
        }
    }

    /**
     * The synchronous check: may {@code after} replace {@code before} (null for a new record)?
     * The built-in caps come first. A managed role that needs admission then asks its provider:
     * a denial or an unavailable provider refuses with its message key, and an allow is checked
     * against its domain limits. The caller stores {@link Admission#record}, so the claims
     * are written in the step that was checked. Call it under the index lock, in that step.
     */
    @Nonnull
    public Admission admit(@Nullable CompanionRecord before, @Nonnull CompanionRecord after) {
        if (after.ownerUuid() == null) {
            return new Admission(null, after);
        }
        return admit(recordsOf.apply(after.ownerUuid()), before, after, providers::decide);
    }

    /**
     * {@link #admit} for a companion that takes another role where it is. The claims stored for the old role do
     * not carry over: {@link Admission#record} has the ones the new role's provider allowed, or none.
     */
    @Nonnull
    public Admission admitRoleChange(@Nonnull CompanionRecord before, @Nonnull CompanionRecord after) {
        CompanionRecord candidate = after.toBuilder().domainClaims(List.of()).build();
        return after.ownerUuid() == null ? new Admission(null, candidate)
                : admit(recordsOf.apply(after.ownerUuid()), before, candidate, providers::decideRoleChange);
    }

    private Admission admit(Collection<CompanionRecord> ownerRecords, @Nullable CompanionRecord before,
                            CompanionRecord after,
                            BiFunction<CompanionRecord, CompanionRecord, ProviderAdmission.Outcome> provider) {
        Denial blocked = deployDenial(before, after);
        if (blocked != null) {
            return new Admission(blocked, after);
        }
        CompanionAdmission.Rules current = rules.get();
        Denial away = awayDenial(before, after, current);
        if (away != null) {
            return new Admission(away, after);
        }
        CompanionAdmission.Refusal caps = CompanionAdmission.check(ownerRecords, before, after, current,
                CompanionAdmission.Provided.none());
        if (caps != null) {
            return new Admission(Denial.of(caps), after);
        }
        ProviderAdmission.Outcome decision = provider.apply(before, after);
        if (!decision.admitted()) {
            Denial builtIn = Denial.of(decision.refusal());
            return new Admission(decision.messageKey() == null ? builtIn
                    : new Denial(decision.refusal(), decision.messageKey()), after);
        }
        if (!decision.asked()) {
            return new Admission(null, after);
        }
        CompanionAdmission.DomainRefusal domain =
                CompanionAdmission.checkDomains(ownerRecords, before, after, decision.provided());
        if (domain != null) {
            return new Admission(new Denial(CompanionAdmission.Refusal.PROVIDER_DENIED, domain.messageKey()), after);
        }
        return new Admission(null, after.toBuilder().domainClaims(decision.provided().claims()).build());
    }

    /**
     * {@link #admit} reduced to why the change is refused, or null when it is admitted. A caller
     * that stores the record itself loses the provider's claims; use {@link #admit} for a change
     * that is then applied.
     */
    @Nullable
    public CompanionAdmission.Refusal refuse(@Nullable CompanionRecord before, @Nonnull CompanionRecord after) {
        return admit(before, after).refusal();
    }

    /**
     * Spec 8.11, lock-free: would {@code candidates}, all new records of {@code owner}, be
     * admitted as a whole? Each is checked with the ones before it counted, claims included.
     * Returns the first denial, or null.
     */
    @Nullable
    public Denial denyBatch(@Nonnull UUID owner, @Nonnull List<CompanionRecord> candidates) {
        List<CompanionRecord> working = new ArrayList<>(recordsOf.apply(owner));
        for (CompanionRecord candidate : candidates) {
            Admission admission = admit(working, null, candidate, providers::decide);
            if (!admission.admitted()) {
                return admission.denial();
            }
            working.add(admission.record());
        }
        return null;
    }

    /** Why a change is refused, with the translation key to show the player. */
    public record Denial(@Nonnull CompanionAdmission.Refusal refusal, @Nonnull String messageKey) {
        /** The built-in message of a refusal that carries no key of its own. */
        @Nonnull
        public static Denial of(@Nonnull CompanionAdmission.Refusal refusal) {
            return new Denial(refusal, switch (refusal) {
                case OWNED -> CompanionAdmission.OWNED_LIMIT_MESSAGE_KEY;
                case DEPLOYED -> CompanionAdmission.DEPLOYED_LIMIT_MESSAGE_KEY;
                case GROUP_OWNED, GROUP_DEPLOYED -> GROUP_LIMIT_MESSAGE_KEY;
                case PROVIDER_DENIED -> CompanionAdmission.PROVIDER_DENIED_MESSAGE_KEY;
                case PROVIDER_UNAVAILABLE -> CompanionAdmission.PROVIDER_UNAVAILABLE_MESSAGE_KEY;
                case DEPLOY_BLOCKED -> CompanionAdmission.DEPLOY_BLOCKED_MESSAGE_KEY;
                case OWNER_AWAY -> CompanionAdmission.OWNER_AWAY_MESSAGE_KEY;
            });
        }
    }

    /** The under-lock check the asynchronous flows call; {@link #deny} in production. */
    @FunctionalInterface
    public interface Check {
        @Nullable
        Denial deny(@Nullable CompanionRecord before, @Nonnull CompanionRecord after,
                    @Nonnull CompanionAdmission.Provided provided);
    }

    /**
     * As {@link #refuse}, with what an admission provider allowed for {@code after}: the built-in
     * caps and each claimed domain's limit are checked in one step. A domain limit names its own
     * message key. Call it under the index lock, in the step that applies the change.
     */
    @Nullable
    public Denial deny(@Nullable CompanionRecord before, @Nonnull CompanionRecord after,
                       @Nonnull CompanionAdmission.Provided provided) {
        if (after.ownerUuid() == null) {
            return null;
        }
        Denial blocked = deployDenial(before, after);
        if (blocked != null) {
            return blocked;
        }
        CompanionAdmission.Rules current = rules.get();
        Denial away = awayDenial(before, after, current);
        if (away != null) {
            return away;
        }
        var ownerRecords = recordsOf.apply(after.ownerUuid());
        CompanionAdmission.Refusal caps = CompanionAdmission.check(ownerRecords, before, after, current,
                CompanionAdmission.Provided.none());
        if (caps != null) {
            return Denial.of(caps);
        }
        CompanionAdmission.DomainRefusal domain = CompanionAdmission.checkDomains(ownerRecords, before, after, provided);
        return domain == null ? null : new Denial(CompanionAdmission.Refusal.PROVIDER_DENIED, domain.messageKey());
    }

    /**
     * Lock-free pre-check for the tame, set-owner and spawn sites, so a capped tame is refused
     * before food is spent or effects play: would a new LIVE companion of {@code roleId} for
     * {@code owner} in {@code world} be refused? A null world checks a companion with no world
     * (the deployed limits are then not checked). The binding check is {@link #admit} under
     * the index lock; this one may miss a change made after it returns.
     */
    @Nullable
    public CompanionAdmission.Refusal precheck(@Nonnull UUID owner, @Nonnull String roleId, @Nullable String world) {
        return precheck(owner, roleId, world, world != null && !world.isBlank());
    }

    /**
     * As {@link #precheck(UUID, String, String)}, for a candidate that is deployed (LIVE in
     * {@code world}) or not. A non-deployed candidate is an ITEM whose home world is {@code world},
     * as a capture into an item creates: it counts toward the owned limits in that world but not
     * toward the deployed limits.
     */
    @Nullable
    public CompanionAdmission.Refusal precheck(@Nonnull UUID owner, @Nonnull String roleId, @Nullable String world,
                                               boolean deployed) {
        Denial denial = precheckDenial(owner, roleId, world, deployed);
        return denial == null ? null : denial.refusal();
    }

    /** As {@link #precheck(UUID, String, String, boolean)}, with the message key of the refusal. */
    @Nullable
    public Denial precheckDenial(@Nonnull UUID owner, @Nonnull String roleId, @Nullable String world,
                                 boolean deployed) {
        CompanionLocation at = deployed && world != null && !world.isBlank()
                ? CompanionLocation.live(world, 0, 0, 0) : CompanionLocation.item();
        CompanionRecord candidate = CompanionRecord.builder(UUID.randomUUID(), roleId, at)
                .ownerUuid(owner).homeWorld(world).build();
        return admit(recordsOf.apply(owner), null, candidate, providers::decide).denial();
    }

    /** The rules the gate checks with now, for callers that check a whole batch (a litter). */
    @Nonnull
    public CompanionAdmission.Rules rules() {
        return rules.get();
    }

    @Nonnull
    private static CompanionAdmission.Rules configuredRules(@Nullable PopulationGroupConfigIndex current) {
        TwGlobalConfig active = TwGlobalConfig.resolveActive();
        TwGlobalConfig global = active == null ? TwGlobalConfig.defaultConfig() : active;
        int ownedLimit = TameworkRuntimeSettings.populationLimitPerPlayerOwnedTotal(
                global.getPopulationLimitPerPlayerOwnedTotal());
        int deployedLimit = TameworkRuntimeSettings.populationLimitPerPlayerDeployedTotal(
                global.getPopulationLimitPerPlayerDeployedTotal());
        boolean perWorld = TameworkRuntimeSettings.populationPerPlayerLimitScope(
                global.getPopulationPerPlayerLimitScope()) == TwGlobalConfig.PerPlayerLimitScope.PER_WORLD;
        PopulationGroupConfigIndex groupIndex = current == null ? PopulationGroupConfigIndex.empty() : current;
        return new CompanionAdmission.Rules(Math.max(0, ownedLimit), Math.max(0, deployedLimit), perWorld,
                groupIndex::resolvePoliciesForRole);
    }
}
