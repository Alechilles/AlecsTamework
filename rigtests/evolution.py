"""An owned adult evolves through the game's own Role action while it is out. It keeps its level on the new form's XP
curve and gains the new form's stat growth. One that grew up from a baby also stays evolved through later life-stage
refreshes and a restart."""
import os
import subprocess
import sys
import time

ABOUT = __doc__
OWNER = "EvoOwner"
SIDE = "survival"
BABY, ADULT, CHAMPION = "Rig_Evolution_Baby", "Rig_Evolution_Adult", "Rig_Evolution_Champion"
Y = 80
AWAY = 14   # blocks south of the pet: outside the adult's 4-block evolution range, still loaded


def close(value, expected):
    return value is not None and abs(float(value) - expected) < 1.0


class Pet:
    """One owned test animal at (x, 80, z)."""

    def __init__(self, t, x, z, role):
        self.t, self.x, self.z = t, x, z
        t.require(bots=[OWNER], preset="tester")
        t.B.use(OWNER)
        self.leave()
        reply = t.wait_hook(f"tw npc spawn tamed {role} --owner {OWNER} --at {x} {Y} {z}",
                            lambda r: r.get("detail") != "provider-decision-pending", side=SIDE, timeout=30)
        self.id = reply.get("entity") if reply.ok else None
        t.check(bool(self.id), f"Spawn an owned {role}", reply.describe())

    def leave(self):
        self.t.B.tp(self.x, Y, self.z + AWAY)

    def approach(self):
        self.t.B.tp(self.x + 3, Y, self.z)

    def state(self):
        return self.t.hook(f"tw debug get companion --entity {self.id}", side=SIDE)

    def npc(self):
        return self.t.B.tk(f"/npc?uuid={self.id}", side=SIDE) or {}

    def wait_role(self, role, timeout):
        return self.t.wait(lambda: (lambda s: s if s.get("role") == role else None)(self.state()), timeout, every=0.2)

    def grow(self, seconds):
        self.t.note(self.t.hook(f"tw debug growth advance {seconds} --entity {self.id}", side=SIDE).describe())

    def evolve(self):
        """Level 5 on the base curve (100 XP a level, 400 in total), then walk up to it."""
        t = self.t
        t.hook_ok(f"tw debug set level 5 --entity {self.id}", side=SIDE)
        before = self.state()
        t.check(before.get("level") == "5" and close(before.get("totalXp"), 400), "The adult is level 5",
                before.describe())
        self.approach()
        evolved = self.wait_role(CHAMPION, 15)
        self.leave()
        return t.check(bool(evolved), "Walking up to the adult makes it evolve while it is out",
                       self.state().describe())


def spawned_adult(t):
    pet = Pet(t, 450, 20, ADULT)
    if not pet.id:
        return
    t.shot("before_evolution")
    if not pet.evolve():
        return
    t.shot("after_evolution")
    after = pet.state()
    # The champion's curve is 1000 XP a level, so level 5 starts at 4000.
    t.check(after.get("level") == "5" and close(after.get("totalXp"), 4000),
            "The evolved form is level 5 on its own XP curve", after.describe())
    t.check(close(pet.npc().get("maxHealth"), 280), "The evolved form has its own max health growth (200 + 4 x 10%)",
            pet.npc().get("maxHealth"))
    t.check(after.get("owner") not in (None, "none"), "The evolved form keeps its owner", after.describe())

    t.say("/give Weapon_Sword_Iron")
    pet.approach()
    swing = t.B.hit(pet.npc()["networkId"], slot="Weapon_Sword_Iron")
    earned = t.wait(lambda: (lambda s: s if float(s.get("totalXp") or 0) != float(after.get("totalXp") or 0)
                             else None)(pet.state()), 5, every=0.5)
    pet.leave()
    if earned:
        t.check(earned.get("level") == "5", "It is still level 5 after it earns XP in its new form", earned.describe())
    else:
        t.unjudged("It is still level 5 after it earns XP in its new form", f"no XP earned: {swing}")


def grown_from_baby(t):
    pet = Pet(t, 418, 20, BABY)
    if not pet.id:
        return
    grown = None
    for _ in range(8):
        pet.grow(600)
        grown = pet.wait_role(ADULT, 1.5)
        if grown:
            break
    if not t.check(bool(grown), "The baby grows into its adult role", pet.state().describe()) or not pet.evolve():
        return
    # Each growth step refreshes the life stage, which used to switch the pet back to the role stored at birth.
    for _ in range(3):
        pet.grow(600)
        time.sleep(1.5)
    saved = pet.state()
    t.check(saved.get("role") == CHAMPION, "Later life-stage refreshes leave it evolved", saved.describe())

    here = os.path.dirname(os.path.abspath(t.B.__file__))
    t.busy_until = time.time() + 600
    try:
        # -B: Studio refuses to run its tools once Python cache files appear beside them.
        out = subprocess.run([sys.executable, "-I", "-B", os.path.join(here, "rig.py"), "restart"],
                             capture_output=True, text=True, cwd=os.path.dirname(here), timeout=590)
    finally:
        t.busy_until = 0.0
    t.note(f"rig.py restart exit {out.returncode}")
    t.wait(lambda: (t.B.me() or {}).get("uuid"), 240, what="The owner is back after the restart")
    t.B.ensure_ready()
    pet.leave()
    if not t.wait(lambda: pet.state().get("role"), 30, what="The pet is loaded after the restart"):
        return
    pet.grow(60)
    time.sleep(1.5)
    back = pet.state()
    t.check(back.get("role") == CHAMPION and back.get("level") == saved.get("level")
            and close(back.get("totalXp"), float(saved.get("totalXp") or 0)),
            "After a restart it is still evolved with the same level and XP", back.describe())


CASES = [spawned_adult, grown_from_baby]
