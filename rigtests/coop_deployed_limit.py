"""Sleeping chickens count toward the deployed limit, and still come out when the owner is over it."""
import json
import os
from pathlib import Path
import sys
from uuid import UUID

# rigtest loads individual test files by path under Python's isolated mode.
sys.path.insert(0, str(Path(__file__).resolve().parent))
import coop_parked_release as coop
from owner_away_breeding import travel

ABOUT = __doc__


def setup(t):
    t.require(bots=[coop.OWNER], preset="tester")
    t.B.use(coop.OWNER)
    coop.set_hour(t, coop.NIGHT)
    # A rerun of one case finds the coop of the first run.
    t.ctx["coop"] = coop.find_coop(t) or coop.place_coop(t)
    if not t.ctx["coop"]:
        raise SystemExit(f"no coop near {coop.SPOT} after the bot's placement (see the notes)")
    t.note(f"coop at {t.ctx['coop']}")


def stock_coop(t, side, at, count):
    x, y, z = at
    for dx in (-2, 2)[:count]:
        if not coop.spawn_owned(t, x + dx, z, side):
            return False
    inside = t.wait_hook(f"tw debug coop advance 1 --at {x} {y} {z} {coop.W}",
                         lambda r: r.ok and r.int("residents") == count, timeout=45, side=side)
    return t.check(inside.ok and inside.int("residents") == count, f"{side} has {count} owned coop residents",
                   inside.lines)


def coop_deployed_limit(t):
    x, y, z = t.ctx["coop"]
    rig = Path(os.environ["RUNE_RIG"])
    sides = json.loads((rig / "rig.json").read_text(encoding="utf-8-sig"))["sides"]
    ids = {s["name"]: s["serverId"] for s in sides}
    network = "dungeon" in ids
    local_count = 1 if network else 2
    path = rig / coop.HUB / "universe/Tamework/Settings/tamework-settings.json"
    original = path.read_bytes()
    settings = json.loads(original)

    def set_limit(limit):
        settings["population"]["limitPerPlayerDeployedTotal"] = limit
        if network:
            settings["population"]["perPlayerLimitScope"] = "Global"
        path.write_text(json.dumps(settings, indent=2), encoding="utf-8")
        t.note(f"deployed limit {limit}: {t.console(coop.HUB, 'tw config reload --world default')}")

    try:
        set_limit(2)
        if not stock_coop(t, coop.HUB, (x, y, z), local_count):
            return
        if network:
            other = "dungeon"
            if not travel(t, other, ids[other], coop.OWNER):
                return
            t.console(other, f"op add {coop.OWNER}")
            preset = t.B.apply_preset("tester")
            if not t.check(preset.get("ok"), f"The owner is ready to place blocks on {other}", preset.get("error")):
                return
            coop.set_hour(t, coop.NIGHT, other)
            other_coop = coop.place_coop(t, other)
            if not t.check(bool(other_coop), f"The owner placed a coop on {other}", other_coop):
                return
            if not stock_coop(t, other, other_coop, 1):
                return
            owner = UUID(t.B.me()["uuid"])
            query = ("SELECT holder FROM tamework_portable_companions "
                     f"WHERE owner_uuid='{owner}' AND location_kind='COOP' AND role_id='Tamed_Chicken'")

            def both_saved():
                return sorted(row[0] for row in t.sql(query)) == sorted(ids.values())

            if not t.check(bool(t.wait(both_saved, 45)), "The shared store holds one coop resident from each server"):
                return
            if not travel(t, coop.HUB, ids[coop.HUB], coop.OWNER):
                return
            t.B.tp(x + 0.5, coop.FEET, z + 4.5)

        # A tamed spawn must see every sleeping resident, the other server's included.
        third = t.hook(f"tw npc spawn tamed {coop.OWNED} --owner {coop.OWNER} --at {x} {coop.FEET} {z + 4}",
                       side=coop.HUB)
        if not t.check(third.refused and "deployed-limit" in (third.reason, third.get("detail")),
                       "A third chicken is refused while two sleep at a limit of two", third.describe()):
            return
        # Over the limit, with every animal asleep: nothing else could ever free a slot.
        set_limit(1)
        coop.set_hour(t, coop.MORNING)
        released = t.wait(lambda: coop.chickens(t)[coop.OWNED] == local_count, 75)
        t.check(bool(released), "The local residents come out although the owner is over the limit of one",
                coop.chickens(t))
    finally:
        path.write_bytes(original)
        t.console(coop.HUB, "tw config reload --world default")


def limits(t, limit):
    """One server: the deployed limit, applied by a config reload."""
    path = Path(os.environ["RUNE_RIG"]) / coop.HUB / "universe/Tamework/Settings/tamework-settings.json"
    settings = json.loads(path.read_text(encoding="utf-8"))
    settings["population"]["limitPerPlayerDeployedTotal"] = limit
    path.write_text(json.dumps(settings, indent=2), encoding="utf-8")
    t.note(f"deployed limit {limit}: {t.console(coop.HUB, 'tw config reload --world default')}")


def residents(t):
    reply = coop.advance(t, 1)
    return reply.int("residents", -1) if reply.ok else -1


def held(t):
    return str((t.B.me() or {}).get("heldItem"))


def use_lantern_on_coop(t):
    x, y, z = t.ctx["coop"]
    t.B.tp(x + 0.5, coop.FEET, z + 3.0)
    if not t.B.aim_block(x, y, z):
        return None
    return t.B.use_item(hold=0.25)


def capture_item_intake(t):
    """Crate animals, tame more, drop the crates into coops: the deposit is where the limit holds."""
    x, _, z = t.ctx["coop"]
    coop.set_hour(t, 12)
    limits(t, 0)
    if not t.check(bool(t.wait(lambda: coop.chickens(t)[coop.OWNED] >= 2, 75)), "Two owned chickens are out by day",
                   coop.chickens(t)):
        return
    t.console(coop.HUB, f"give {coop.OWNER} RH_Soul_Lantern --quantity=1")
    for _ in range(4):
        near = [e for e in coop.near_point(t, x, z, 24, "Chicken") if e.get("role") == coop.OWNED]
        if not near:
            break
        t.B.tp_near(near[0], gap=2.0)
        t.B.select("RH_Soul_Lantern")
        hit = t.B.hit(near[0].get("networkId") or coop.OWNED, slot="RH_Soul_Lantern", tries=2)
        t.note(f"capture: {hit}")
        if "Filled" in held(t):
            break
    if not t.check("Filled" in held(t), "One chicken is captured into the lantern", held(t)):
        return
    coop.set_hour(t, coop.NIGHT)
    if not t.check(bool(t.wait(lambda: residents(t) == 1, 45)), "The other chicken sleeps in the coop", residents(t)):
        return
    limits(t, 1)
    used = use_lantern_on_coop(t)
    coop.sleep(t, 3, "a refused deposit settles")
    t.check("Filled" in held(t) and residents(t) == 1 and coop.chickens(t)[coop.OWNED] == 0,
            "At the limit the filled lantern is refused and the animal stays in it",
            f"held {held(t)}, residents {residents(t)}, out {coop.chickens(t)}, use {used}, "
            f"messages {t.B.messages()[-3:]}")
    limits(t, 2)
    used = use_lantern_on_coop(t)
    took = t.wait(lambda: residents(t) == 2 and "Filled" not in held(t), 15)
    t.check(bool(took), "Within the limit the same lantern goes in and is emptied",
            f"held {held(t)}, residents {residents(t)}, use {used}")


def broken_coop(t):
    """An owner over the limit breaks the coop: every resident comes out beside it."""
    x, y, z = t.ctx["coop"]
    if not t.check(bool(t.wait(lambda: residents(t) == 2, 45)), "Two residents sleep in the coop", residents(t)):
        return
    limits(t, 1)
    mark = t.log.mark()
    t.console(coop.HUB, f"gamemode creative {coop.OWNER}")
    t.B.select("9")                 # an empty hand: a weapon swings instead of breaking
    t.B.tp(x + 0.5, coop.FEET, z + 3.0)
    t.B.aim_block(x, y, z)
    t.note(f"break: {t.B.use_item(hold=1.5, right=False)}")
    gone = t.wait(lambda: coop.find_coop(t) is None, 15)
    if not t.check(bool(gone), "The coop is broken", coop.find_coop(t)):
        return
    out = t.wait(lambda: coop.chickens(t)[coop.OWNED] == 2, 30)
    stuck = t.log.since(mark, regex=r"stays in the coop for Recover", noise=True) or []
    t.check(bool(out) and not stuck, "Both residents come out although the owner is over the limit of one",
            f"{coop.chickens(t)}, stuck {stuck}")
    limits(t, 0)


CASES = [coop_deployed_limit, capture_item_intake, broken_coop]
