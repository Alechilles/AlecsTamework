"""A tamed animal's harvest cooldown keeps counting while its ground is unloaded and pauses only while its owner is
offline (the first 72 hours offline count as nothing; after that offline time counts again). Judged from the
`harvestRemainingMs` of `tw debug get companion --entity <uuid>`, which reads the animal's own progression clock, the
clock breeding cooldowns use too. That clock runs in game time (HarvestTimeout PT11H is 11 game hours), so setup
measures how many game ms pass per real ms while the owner is online and nearby, and each case judges in real seconds.

Cases (setup spawns one owned Tamed_Cow and starts its harvest cooldown with `tw debug set harvestready --mode=false`):
  away_keeps_counting  the owner flies 4000 blocks off until the cow's ground unloads, stays away a minute, comes back:
                       the cooldown dropped by about the whole time away.
  offline_pauses       the owner logs off for a minute and comes back: the cooldown dropped by little more than the
                       seconds the owner was online between the two reads.
  after_grace_counts   the owner logs off and `tw debug owner offline-age <owner> 259200` puts their logout 72 hours
                       back: the time offline after that counts again.

    py -3 -I <Rune_MCP>/tools/rigtest.py run rigtests/cooldown_offline_clock.py --env rigtests/cooldown_offline_clock.env.json --stall 400

Opens a game window: tell the human first. About 8 minutes with the environment's start (each logoff and return of
the bot takes 1 to 2 minutes).
"""
import time

ABOUT = "a harvest cooldown counts while the ground is unloaded and pauses only while the owner is offline"
OWNER = "ClockOwner"
SIDE = "survival"
ROLE = "Tamed_Cow"
HOME = (600, 80, 0)
AWAY = (4600, 140, 0)
GRACE_S = 72 * 3600


def remaining(t, uuid):
    """The cow's harvest cooldown left in ms, or None when the cow is not loaded."""
    r = t.hook(f"tw debug get companion --entity {uuid}", side=SIDE)
    v = r.get("harvestRemainingMs")
    return int(v) if v is not None and str(v).isdigit() else None


def go_home(t):
    t.B.use(OWNER)
    t.B.ensure_ready()
    t.console(SIDE, f"tp {OWNER} {HOME[0] + 4} {HOME[1] + 1} {HOME[2] + 4}")


def loaded(t, uuid, timeout=60):
    return t.wait(lambda: remaining(t, uuid), timeout, every=2)


def owner_down(t):
    t.progress("owner logs off")
    t.busy_until = time.time() + 60
    try:
        return t.B.stop_bot(OWNER)
    finally:
        t.busy_until = 0.0
        t.progress()


def owner_up(t):
    t.progress("owner logs back on")
    t.busy_until = time.time() + 600
    try:
        res = t.B.up_many([OWNER], multi=True, preset="tester")
    finally:
        t.busy_until = 0.0
        t.progress()
    ok = bool(res.get("ok"))
    if ok:
        go_home(t)
    return ok


def setup(t):
    t.require(bots=[OWNER], preset="tester")
    t.B.use(OWNER)
    t.console(SIDE, f"gamemode creative {OWNER}")          # flying keeps a teleport from falling
    t.ctx["owner"] = t.B.me()["uuid"]
    go_home(t)
    reply = t.wait_hook(f"tw npc spawn tamed {ROLE} --owner {OWNER} --at {HOME[0]} {HOME[1]} {HOME[2]}",
                        lambda r: r.get("detail") != "provider-decision-pending", side=SIDE, timeout=30)
    if not reply.ok or not reply.get("entity"):
        raise SystemExit(f"could not spawn the owned cow: {reply.describe()}")
    uuid = reply.get("entity")
    t.ctx["cow"] = uuid
    set_ = t.console(SIDE, f"tw debug set harvestready --mode=false --entity {uuid}")
    t.note(f"cow {uuid}; harvestready false: {set_}")
    left = loaded(t, uuid, 20)
    if not left or left < 3_600_000:
        raise SystemExit(f"the cow's harvest cooldown did not start (harvestRemainingMs={left})")
    t.note(f"harvest cooldown: {left / 3_600_000:.2f} game h")
    a, t0 = loaded(t, uuid), time.time()
    time.sleep(20)
    b, t1 = loaded(t, uuid), time.time()
    rate = (a - b) / ((t1 - t0) * 1000)
    if not rate > 0:
        raise SystemExit(f"the cooldown did not run with the owner online and near ({a} -> {b})")
    t.ctx["rate"] = rate
    t.note(f"game time runs {rate:.1f}x real time")


def real_s(t, game_ms):
    """A drop in the cooldown, in real seconds at the online rate."""
    return game_ms / t.ctx["rate"] / 1000


def away_keeps_counting(t):
    uuid = t.ctx["cow"]
    go_home(t)
    before = loaded(t, uuid)
    t0 = time.time()
    t.console(SIDE, f"tp {OWNER} {AWAY[0]} {AWAY[1]} {AWAY[2]}")
    t.progress("waiting for the cow's ground to unload")
    gone = t.wait(lambda: remaining(t, uuid) is None, 180, every=3)
    if not gone:
        return t.unjudged("the cow's ground unloads while the owner is 4000 blocks away", "still loaded after 180 s")
    t.check(True, "the cow's ground unloads while the owner is 4000 blocks away", f"after {time.time() - t0:.0f} s")
    time.sleep(60)
    go_home(t)
    after = loaded(t, uuid)
    elapsed_ms = (time.time() - t0) * 1000
    if not t.check(after is not None, "the cow is there again when the owner comes back"):
        return
    drop = real_s(t, before - after)
    t.check(drop >= 0.9 * elapsed_ms / 1000 - 5,
            "while its ground was unloaded the cooldown kept counting (it dropped by about the whole time away)",
            f"counted {drop:.0f} real s of {elapsed_ms / 1000:.0f} s away")


def offline_pauses(t):
    uuid, owner = t.ctx["cow"], t.ctx["owner"]
    go_home(t)
    before = loaded(t, uuid)
    t0 = time.time()
    owner_down(t)
    off = time.time()
    time.sleep(60)
    if not owner_up(t):
        return t.unjudged("the owner logs back on")
    on = time.time()
    after = loaded(t, uuid)
    t1 = time.time()
    if not t.check(after is not None, "the cow is there again when the owner logs back on"):
        return
    drop = real_s(t, before - after) * 1000
    online_ms = ((off - t0) + (t1 - on)) * 1000
    offline_ms = (on - off) * 1000
    t.note(f"online {online_ms / 1000:.0f} s (plus the time logging on), offline {offline_ms / 1000:.0f} s, dropped {drop / 1000:.0f} s")
    t.check(drop < online_ms + 0.5 * offline_ms,
            "while the owner was offline the cooldown paused (it dropped by about the time they were online)",
            f"dropped {drop / 1000:.0f} s; online {online_ms / 1000:.0f} s, offline {offline_ms / 1000:.0f} s")


def after_grace_counts(t):
    uuid, owner = t.ctx["cow"], t.ctx["owner"]
    go_home(t)
    before = loaded(t, uuid)
    t0 = time.time()
    owner_down(t)
    time.sleep(3)
    aged = t.hook(f"tw debug owner offline-age {owner} {GRACE_S}", side=SIDE)
    if not t.check(aged.ok, "the owner's logout is put 72 hours back", aged.describe()):
        owner_up(t)
        return
    time.sleep(45)
    if not owner_up(t):
        return t.unjudged("the owner logs back on")
    after = loaded(t, uuid)
    elapsed_ms = (time.time() - t0) * 1000
    if not t.check(after is not None, "the cow is there again when the owner logs back on"):
        return
    drop = real_s(t, before - after)
    t.check(drop >= 0.9 * elapsed_ms / 1000 - 5,
            "past 72 hours offline the time counts again (the cooldown dropped by about the whole time)",
            f"counted {drop:.0f} real s of {elapsed_ms / 1000:.0f} s")


CASES = [away_keeps_counting, offline_pauses, after_grace_counts]
