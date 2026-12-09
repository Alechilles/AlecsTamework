"""A ready pair whose calf an owner cap would refuse stays off cooldown, and goes on cooldown once a calf is born."""
import json
import os
from pathlib import Path
import time

ABOUT = __doc__
OWNER = "CapOwner"
SIDE = "survival"
ADULT, CALF = "Tamed_Cow", "Tamed_Cow_Calf"
CENTER = (418, 80, 20)


def enable_parent(t, entity, x):
    npc = t.B.tk(f"/npc?uuid={entity}", side=SIDE)

    def on_card():
        return str(t.B.me().get("openPage")).endswith("TameworkCompanionCardPage")

    for z in (20, 12):
        t.B.tp(x, 80, z)
        opened = t.B.interact(npc["networkId"])
        if t.wait(on_card, 3):
            break
    else:
        return t.check(False, "The owner opened this parent's companion card", opened)

    # The rig's 1280x720 companion card for a cow. Hold keeps the pair within range.
    t.B.click(901, 316)

    def enabled():
        state = t.hook(f"tw debug get companion --entity {entity}", side=SIDE)
        if state.ok and state.get("breedingReady") is not None:
            return True
        if on_card():
            t.B.click(857, 409)
        return False

    result = t.wait(enabled, 10, every=1.5)
    t.B.ensure_ready()
    return t.check(bool(result), "The owner enabled passive breeding for this parent", entity)


def capped_breeding(t):
    rig = Path(os.environ["RUNE_RIG"])
    t.require(bots=[OWNER], preset="tester")
    t.B.use(OWNER)
    path = rig / SIDE / "universe/Tamework/Settings/tamework-settings.json"
    original = path.read_bytes()
    settings = json.loads(original)

    def apply(passive, owned_limit):
        settings["breeding"].update(passiveBreedingEnabled=passive, genderEnabled=False, requiresHappiness=False)
        settings.setdefault("population", {})["limitPerPlayerOwnedTotal"] = owned_limit
        path.write_text(json.dumps(settings, indent=2), encoding="utf-8")
        t.note(t.console(SIDE, "tw config reload --world default"))

    def animals():
        x, y, z = CENTER
        rows = t.B.tk(f"/entities?world=default&x={x}&y={y}&z={z}&r=48&role=Cow", side=SIDE)
        if not isinstance(rows, list):
            raise ValueError(f"Missing animal census on {SIDE}: {rows}")
        return [r for r in rows if r.get("alive", True)]

    def companion(entity):
        return t.hook(f"tw debug get companion --entity {entity}", side=SIDE)

    try:
        apply(False, 0)
        t.B.tp(*CENTER)
        owner_id = t.B.me()["uuid"]
        t.note(t.say("/prof admin setlevel husbandry 99"))
        t.note(t.say("/tw card card"))
        t.console(SIDE, "time 8 --world default")
        rows = animals()
        if rows:
            t.unjudged("The arena starts with no cows", rows)
            return
        parents = []
        for x in (414, 422):
            reply = t.wait_hook(f"tw npc spawn tamed {ADULT} --owner {OWNER} --at {x} 80 16",
                                lambda r: r.get("detail") != "provider-decision-pending", side=SIDE, timeout=30)
            if not t.check(reply.ok and reply.get("entity"), "Spawn an owned parent", reply.describe()):
                return
            entity = reply.get("entity")
            parents.append(entity)
            t.hook(f"tw debug set happiness 100 --entity {entity}", side=SIDE)
            fertility = t.hook(f"tw debug set traits Trait_Fertility 1 --entity {entity}", side=SIDE)
            if not fertility.ok:
                t.unjudged("Set the pair's fertility for a deterministic litter", fertility.describe())
                return
            if not enable_parent(t, entity, x):
                return
        # The owner has exactly the two parents, so an owned limit of 2 refuses any calf.
        apply(True, 2)

        def ready():
            states = [companion(p) for p in parents]
            return all(s.ok and s.get("breedingReady") == "true" for s in states)

        if not t.check(bool(t.wait(ready, 65)), "Both parents are breeding-ready under the full owned limit"):
            return
        # The shipped livestock pack sweeps every 30 seconds. Keep observing for two full sweeps.
        deadline = time.monotonic() + 65
        while time.monotonic() < deadline:
            rows = animals()
            states = [companion(p) for p in parents]
            if any(r["role"] == CALF for r in rows):
                t.check(False, "No calf is born past the full owned limit", rows)
                return
            if any(not s.ok or s.int("breedingCooldownRemainingMs") != 0 for s in states):
                t.check(False, "A pair whose calf the owned limit refuses starts no breeding cooldown",
                        [s.describe() for s in states])
                return
            time.sleep(2)
        t.check(True, "Across two sweeps under the full owned limit: no calf and no breeding cooldown")

        apply(True, 0)
        calf = t.wait(lambda: next((r for r in animals() if r["role"] == CALF), None), 100)
        if not t.check(bool(calf), "The same pair produced a calf once the limit was lifted", calf):
            return
        npc = t.B.tk(f"/npc?networkId={calf['networkId']}&world=default", side=SIDE)
        child = companion(npc["uuid"])
        t.check(child.ok and child.get("owner") == owner_id, "The calf belongs to the owner", child.describe())
        states = [companion(p) for p in parents]
        t.check(all(s.ok and s.int("breedingCooldownRemainingMs") > 0 for s in states),
                "Both parents went on breeding cooldown once the calf was born", [s.describe() for s in states])
    finally:
        path.write_bytes(original)
        t.console(SIDE, "tw config reload --world default")


CASES = [capped_breeding]
