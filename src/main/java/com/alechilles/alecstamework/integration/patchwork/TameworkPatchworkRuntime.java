package com.alechilles.alecstamework.integration.patchwork;

import com.alechilles.patchwork.embedded.EmbeddedPatchworkBootstrap;
import com.alechilles.patchwork.embedded.EmbeddedPatchworkService;
import com.alechilles.patchwork.embedded.PatchworkContributionHandle;
import com.alechilles.patchwork.embedded.PatchworkHostContribution;
import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.alechilles.alecstamework.settings.mods.ModSettingsService;
import com.alechilles.patchwork.embedded.PatchworkRegenerationResult;
import com.google.gson.JsonElement;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Owns Tamework's embedded Patchwork service lifecycle until the host contribution and reload bridge
 * are installed.
 */
public final class TameworkPatchworkRuntime implements AutoCloseable {
    /**
     * How long close waits for a regeneration pass Tamework requested. A full pass can take
     * several seconds after boot; while one runs, Patchwork cannot unregister the contribution.
     */
    private static final long REGENERATION_CLOSE_WAIT_SECONDS = 30L;

    private final JavaPlugin plugin;
    private final Set<CompletableFuture<?>> regenerationsInFlight = ConcurrentHashMap.newKeySet();
    private final Function<JavaPlugin, EmbeddedPatchworkService> bootstrap;
    private final Function<JavaPlugin, PatchworkHostContribution> contributionFactory;
    private EmbeddedPatchworkService service;
    private PatchworkContributionHandle contributionHandle;
    private boolean closed;

    /** Creates a runtime that uses Patchwork's production embedded bootstrap. */
    public TameworkPatchworkRuntime(JavaPlugin plugin, Supplier<Map<String, JsonElement>> settingValues) {
        this(plugin, EmbeddedPatchworkBootstrap::bootstrap,
                candidate -> new TameworkPatchworkContribution(
                        candidate.getManifest().getVersion().toString(), settingValues));
    }

    TameworkPatchworkRuntime(
            JavaPlugin plugin,
            Function<JavaPlugin, EmbeddedPatchworkService> bootstrap,
            Function<JavaPlugin, PatchworkHostContribution> contributionFactory) {
        this.plugin = plugin;
        this.bootstrap = Objects.requireNonNull(bootstrap, "bootstrap");
        this.contributionFactory = Objects.requireNonNull(contributionFactory, "contributionFactory");
    }

    /** Starts the embedded service once and makes its elected generated root available. */
    public synchronized void start() {
        if (service != null) {
            return;
        }
        if (closed) {
            throw new IllegalStateException("Embedded Patchwork runtime is closed.");
        }

        EmbeddedPatchworkService candidate = Objects.requireNonNull(
                bootstrap.apply(plugin),
                "Embedded Patchwork bootstrap returned no service."
        );
        try {
            candidate.start();
            PatchworkContributionHandle handle = Objects.requireNonNull(
                    candidate.registerContribution(Objects.requireNonNull(contributionFactory.apply(plugin), "contribution")),
                    "Embedded Patchwork contribution registration returned no handle."
            );
            service = candidate;
            contributionHandle = handle;
        } catch (RuntimeException | Error exception) {
            closeFailedCandidate(candidate, exception);
            throw exception;
        }
    }

    /** Returns the generated root only while the embedded service remains active. */
    public synchronized Path generatedPatchRoot() {
        if (service == null) {
            throw new IllegalStateException("Embedded Patchwork is not active.");
        }
        return Objects.requireNonNull(
                service.generatedPatchRoot(),
                "Active Patchwork runtime returned no generated root."
        );
    }

    /**
     * Asks the elected runtime to regenerate patches, for example after a mod setting changed.
     * Completes with {@link ModSettingsService.ApplyOutcome#NOT_REGENERATED} when no pass started.
     */
    public CompletionStage<ModSettingsService.ApplyOutcome> requestRegeneration() {
        EmbeddedPatchworkService current;
        synchronized (this) {
            current = service;
        }
        if (current == null) {
            return CompletableFuture.completedFuture(ModSettingsService.ApplyOutcome.NOT_REGENERATED);
        }
        CompletableFuture<PatchworkRegenerationResult> pass = current.requestRegeneration().toCompletableFuture();
        regenerationsInFlight.add(pass);
        pass.whenComplete((ignoredResult, ignoredFailure) -> regenerationsInFlight.remove(pass));
        return pass.thenApply(TameworkPatchworkRuntime::outcome);
    }

    static ModSettingsService.ApplyOutcome outcome(PatchworkRegenerationResult result) {
        if (result == null || !result.started()) return ModSettingsService.ApplyOutcome.NOT_REGENERATED;
        if (result.failedTargets() > 0) return ModSettingsService.ApplyOutcome.PATCH_FAILURES;
        if (result.restartRequiredTargets() > 0) return ModSettingsService.ApplyOutcome.RESTART_REQUIRED;
        return ModSettingsService.ApplyOutcome.APPLIED;
    }

    /**
     * Closes the active embedded service. A failed close deliberately retains the service so a later
     * shutdown attempt can retry it.
     */
    @Override
    public synchronized void close() {
        if (service == null) {
            closed = true;
            return;
        }

        if (contributionHandle != null) {
            // Unregistering replays contributions, which fails while a pass is still running.
            awaitRegenerationsInFlight();
            contributionHandle.close();
            contributionHandle = null;
        }
        service.close();
        service = null;
        closed = true;
    }

    private void awaitRegenerationsInFlight() {
        CompletableFuture<?>[] pending = regenerationsInFlight.toArray(CompletableFuture[]::new);
        if (pending.length == 0) {
            return;
        }
        if (plugin != null) {
            plugin.getLogger().at(Level.INFO).log(
                    "Waiting up to %d s for the Patchwork regeneration pass to finish before shutdown.",
                    REGENERATION_CLOSE_WAIT_SECONDS);
        }
        try {
            CompletableFuture.allOf(pending).get(REGENERATION_CLOSE_WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException ignored) {
            // A failed pass is reported to its requester; a pass still running makes close fail and retry.
        }
    }

    private static void closeFailedCandidate(EmbeddedPatchworkService candidate, Throwable startFailure) {
        try {
            candidate.close();
        } catch (RuntimeException | Error closeFailure) {
            startFailure.addSuppressed(closeFailure);
        }
    }
}
