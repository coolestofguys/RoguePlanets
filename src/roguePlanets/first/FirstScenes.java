package roguePlanets.first;

import java.awt.Color;
import java.util.List;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.loading.VariantSource;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.fleet.FleetMemberType;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.ids.HullMods;
import com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity;
import com.fs.starfarer.api.util.Misc;

/**
 * Every conversation in "The First". The world-facing text (README, forum) only teases this storyline; everything
 * it actually reveals is here.
 */
public class FirstScenes {

    /** What opening the Pathfinder Relay's data core costs. Supplies are used up; the machinery is only needed. */
    public static final int RELAY_SUPPLIES = 30;
    public static final int RELAY_MACHINERY = 20;

    private static final Color GOLD = FirstStory.PATHFINDER_COLOR;
    private static final Color PALE = FirstStory.UNKNOWN_COLOR;
    /** Memory key: the player has turned the race down at least once, so later hails skip the introductions. */
    static final String K_DECLINED = "$tf_raceDeclined";

    // ---------------------------------------------------------------- entry point from rules.csv (TfOpen)

    /** Hands an open interaction dialog over to the right conversation. Returns false if the target isn't ours. */
    public static boolean open(InteractionDialogAPI dialog, SectorEntityToken target) {
        if (dialog == null || target == null) return false;
        String kind = target.getMemoryWithoutUpdate().getString(FirstStory.E_KIND);
        if (kind == null) return false;
        if ("envoy".equals(kind) && target instanceof CampaignFleetAPI) {
            if (FirstEnvoy.openInDialog(dialog, (CampaignFleetAPI) target)) return true;
            FirstDialogue d = new FirstDialogue("x", "Cut the comm link");
            if (FirstStory.isOver()) {
                d.node("x").person(FirstStory.getPathfinder())
                    .pf("We're going home, surveyor. Go well.");
            } else if (FirstEnvoy.isEscorting() && FirstStory.getOtherPlanet() != null) {
                d.node("x").person(FirstStory.getPathfinder())
                    .pf("We'll be in orbit over " + FirstStory.getOtherPlanet().getName() + ". Go and look. We'll wait.");
            } else {
                d.node("x").say("The Pathfinder Envoy keeps its distance and doesn't answer your hail.");
            }
            d.takeOver(dialog);
            return true;
        }
        FirstDialogue d;
        if ("marker".equals(kind)) d = markerScene();
        else if ("relay".equals(kind)) d = relayScene();
        else if ("unknown".equals(kind)) d = unknownScene();
        else return false;
        d.takeOver(dialog);
        return true;
    }

    // ---------------------------------------------------------------- small helpers

    private static String first() {
        PlanetAPI p = FirstStory.getFirstPlanet();
        return p == null ? "that world" : p.getName();
    }

    private static String margin(float days) {
        if (days < 1f) return "a few hours";
        if (days < 2f) return "a day";
        return Math.round(days) + " days";
    }

    private static TextPanelAPI text(FirstDialogue d) {
        return d.getDialog() == null ? null : d.getDialog().getTextPanel();
    }

    // ---------------------------------------------------------------- the Primacy Marker

    static FirstDialogue markerScene() {
        final FirstDialogue d = new FirstDialogue("m0", null);

        if (FirstStory.getStage() != FirstStory.S_MARKER) {
            d.node("m0").showEntity()
                .say("The marker's lamp still pulses a slow, patient gold. The recording hasn't changed.");
            return d;
        }

        d.node("m0").showEntity()
            .say("The beacon is a Domain survey pattern, the kind your salvage crews only know from wrecks. Its casing is "
                + "pitted from a long life in vacuum, but the lamp on top is new. It pulses a slow, patient gold.")
            .say("It is transmitting on a loop, on a band nobody has used since the Gates went dark.");
        d.node("m0").choice("Listen to the transmission", "m1");
        d.node("m0").choice("Leave it for now", null);

        d.node("m1")
            .voice("Primacy Marker", "Domain Pathfinder Corps. Survey record, world " + first() + ". Primacy: CONTESTED.", GOLD)
            .say("A pause. Then a second voice, human and tired, recorded much more recently than the first.")
            .voice("Recorded voice", "We reached " + first() + " a few days behind you. Your survey was already on the "
                + "local net, with your transponder code and the date.", GOLD)
            .voice("Recorded voice", "The Corps has been first on four hundred and twelve worlds. We have never been "
                + "second. There is a protocol for it. Nobody ever had to read it.", GOLD)
            .voice("Recorded voice", "The protocol says: ask how.", GOLD)
            .voice("Recorded voice", "We have left a relay open, further out. It will tell you who we are. We would like "
                + "to know who you are.", GOLD);
        d.node("m1").choice("Copy the coordinates", "m2");
        d.node("m1").choice("Reply on the same band", "m1b");

        d.node("m1b")
            .say("You send a greeting. The marker doesn't answer. It's only a recording, and whoever made it has already "
                + "moved on. The coordinates repeat at the end of every loop.");
        d.node("m1b").choice("Copy the coordinates", "m2");

        d.node("m2").onEnter(new Runnable() {
            public void run() { FirstStory.placeRelay(); }
        }).say(new FirstDialogue.Text() {
            public String get() {
                SectorEntityToken relay = FirstStory.getRelay();
                if (relay == null || FirstStory.getStage() != FirstStory.S_RELAY) {
                    return "The coordinates don't resolve to anything on your charts. Perhaps they will make more sense later.";
                }
                return "The coordinates point to the " + FirstStory.systemName(relay) + " system. Nobody lives there.";
            }
        });
        return d;
    }

    // ---------------------------------------------------------------- the Pathfinder Relay

    private static boolean canOpenRelay() {
        CargoAPI c = Global.getSector().getPlayerFleet().getCargo();
        return c.getSupplies() >= RELAY_SUPPLIES && c.getCommodityQuantity(Commodities.HEAVY_MACHINERY) >= RELAY_MACHINERY;
    }

    static FirstDialogue relayScene() {
        if (FirstStory.isOver()) return FirstAfter.relayScene(); // what waits there depends on the ending
        final FirstDialogue d = new FirstDialogue("r0", null);

        if (FirstStory.getStage() != FirstStory.S_RELAY) {
            d.node("r0").showEntity()
                .say("The relay's dish is still turning, transmitting into the dark.");
            return d;
        }

        d.node("r0").showEntity()
            .say("The relay is a Domain survey tender that has been taken apart and put back together more times than "
                + "anyone could count. Patches over patches. The reactor is cold, except for one line feeding a data core "
                + "and a single cryo bay.")
            .say("The cryo bay is empty. The frost on its glass is fresh.")
            .say("The data core sits behind a physical seal. Your engineers can cut it open without wiping it, but it will "
                + "take " + RELAY_MACHINERY + " heavy machinery and " + RELAY_SUPPLIES + " supplies, which will be used up.")
            .say(new FirstDialogue.Text() {
                public String get() {
                    CargoAPI c = Global.getSector().getPlayerFleet().getCargo();
                    return "You have " + (int) c.getSupplies() + " supplies and "
                        + (int) c.getCommodityQuantity(Commodities.HEAVY_MACHINERY) + " heavy machinery.";
                }
            });
        d.node("r0").choice("Open the data core", "r1")
            .enabledIf(new FirstDialogue.Check() {
                public boolean ok() { return canOpenRelay(); }
            }, "You need " + RELAY_SUPPLIES + " supplies and " + RELAY_MACHINERY + " heavy machinery.")
            .run(new Runnable() {
                public void run() {
                    Global.getSector().getPlayerFleet().getCargo().removeSupplies(RELAY_SUPPLIES);
                    if (text(d) != null) AddRemoveCommodity.addCommodityLossText(Commodities.SUPPLIES, RELAY_SUPPLIES, text(d));
                    FirstStory.setStage(FirstStory.S_CHALLENGE);
                }
            });
        d.node("r0").choice("Leave it for now", null);

        // Read in three short parts rather than one long block
        d.node("r1")
            .say("It takes most of a day. When the seal finally gives, the core is warm and running, as if it had been waiting.")
            .voice("Relay core", "Domain Pathfinder Corps. Charter: precede the Gates. Chart every world before the colony "
                + "ships arrive, so that no one ever lands somewhere unknown.", GOLD)
            .say("Someone has written the Corps' motto on the inside of the seal, by hand, in old Domain script. Your science "
                + "officer translates it: FIRST, SO THAT NO ONE ARRIVES ALONE.");
        d.node("r1").choice("Read the crew logs", "r2");

        d.node("r2")
            .voice("Relay core", "Crew rotation log. No word from the Domain since the Gates went dark. Survey continues.", GOLD)
            .say("The same entry repeats with different names for a very long time. Long enough that the oldest names "
                + "belonged to living people when the Collapse happened.");
        d.node("r2").choice("Open the survey index", "r3");

        d.node("r3")
            .say("Four hundred and twelve worlds, each with a survey date and one word. HELD. HELD. HELD.")
            .say("The newest entry is " + first() + ". It says CONTESTED, and the field for the surveyor holds your "
                + "transponder code.")
            .voice("Relay core", "Standing order: if the contesting party opens this core, transmit.", GOLD)
            .say("Outside, the relay's dish begins to turn. Somewhere out there, somebody is about to learn that you came.");
        return d;
    }

    // ---------------------------------------------------------------- the marker that isn't theirs

    static FirstDialogue unknownScene() {
        final FirstDialogue d = new FirstDialogue("u0", null);
        int stage = FirstStory.getStage();

        if (stage != FirstStory.S_OTHER) {
            d.node("u0").showPlanet(FirstStory.getOtherPlanet())
                .say("The pillar's pale light still breathes beneath the stone. The runes it carved for you are crisp at the "
                    + "bottom of the list.");
            if ("witness".equals(FirstStory.getEnding())) {
                d.node("u0").say("Beside it, a small gold lamp blinks, almost in time.");
            }
            return d;
        }

        d.node("u0").showPlanet(FirstStory.getOtherPlanet())
            .say("Your sensors pick up a second beacon on the surface, half-buried in a shelf of broken crust. It isn't a "
                + "Pathfinder design. It doesn't match anything in your library.")
            .say("Your engineers can't find a power source. The beacon is running anyway.");
        d.node("u0").choice("Take a shuttle down", "u1");
        d.node("u0").choice("Leave it for now", null);

        d.node("u1")
            .say("The shuttle sets down on a plain of black, glassy rock. Up close, the beacon is a single pillar of dark "
                + "stone, twice the height of a person, rising out of the broken crust as if it had grown there. A pale light "
                + "moves slowly beneath its surface, dimming and brightening like something breathing.")
            .say("The shuttle's instruments can't agree on how old it is. They only agree that it is older than anything "
                + "your crew has ever touched.");
        d.node("u1").choice("Look closer at the pillar", "u1b");

        d.node("u1b")
            .say("Its faces are cut with runes: dense, angular glyphs that seem to shift at the edge of your vision, laid out "
                + "in neat rows one beneath another like lines in a list. The rows near the top are so ancient they have "
                + "worn down to shallow ripples in the stone. Only the bottom row is still crisp, every glyph cut sharp and deep.")
            .say("Then, while your crew watches, the light inside the pillar gathers below that last row. Stone hisses and "
                + "flakes away, and a new row of runes begins to burn itself into the surface beneath all the others.");
        d.node("u1b").choice("Scan the new row", "u2");

        d.node("u2")
            .say("Your science officer runs the scan three times, hands not quite steady. The runes themselves don't "
                + "translate, but the way they are arranged does: every row is a date, followed by a set of coordinates.")
            .say("The new row's date is today. Its coordinates are the exact spot where your shuttle just touched down, to "
                + "the meter. The fresh glyphs are still glowing faintly as they cool.")
            .say("The crisp row above yours records the first Pathfinder landing here, from before the Collapse. Every "
                + "worn row above that is another landing, each one older than the last, going back further than anyone "
                + "can read.");
        d.node("u2").choice("\"It's a ledger.\"", "u3");
        d.node("u2").choice("Say nothing", "u3").gray();

        d.node("u3").onEnter(new Runnable() {
            public void run() {
                FirstStory.setStage(FirstStory.S_FINAL);
                FirstEnvoy.clearRetry();
            }
        })
            .say("The pillar doesn't react to you. It doesn't need to. Whoever carved its first row wanted a record of "
                + "everyone who came after them. They were here first, longer ago than there have been people, and the pillar is still "
                + "taking attendance.")
            .say("You lift off. Below you, the newest runes are still glowing, a thin line of pale light against the dark stone.");
        return d;
    }

    // ---------------------------------------------------------------- the Envoy

    /** @param viaComms the game's fleet encounter has already shown the hail and opened the link */
    static FirstDialogue envoyScene(final CampaignFleetAPI f, String purpose, boolean viaComms) {
        FirstDialogue d = null;
        String first = null;
        if (FirstEnvoy.P_CHALLENGE.equals(purpose) && FirstStory.getStage() == FirstStory.S_CHALLENGE) { d = challenge(f); first = "c0"; }
        else if (FirstEnvoy.P_LEDGER.equals(purpose) && FirstStory.getStage() == FirstStory.S_RACE) { d = ledger(f); first = "l0"; }
        else if (FirstEnvoy.P_FINAL.equals(purpose) && FirstStory.getStage() == FirstStory.S_FINAL) { d = answer(f); first = "a0"; }
        if (d != null && viaComms) d.startAt(first);
        return d;
    }

    private static void hail(FirstDialogue d, CampaignFleetAPI f, String next) {
        d.node("hail").fleetInfo(f)
            .colored("You're being hailed by the " + f.getName() + ".", GOLD);
        d.node("hail").choice("Open a comm link", next);
    }

    // ---- 1. the challenge

    private static FirstDialogue challenge(final CampaignFleetAPI f) {
        final FirstDialogue d = new FirstDialogue("hail", "Cut the comm link");
        PlanetAPI pick = FirstStory.pickRaceTarget(Global.getSector().getPlayerFleet().getLocationInHyperspace(),
            FirstStory.usedLocations());
        if (pick == null) pick = FirstStory.getFirstPlanet();
        final PlanetAPI target = pick;

        d.onEnd(new Runnable() {
            public void run() {
                // accepted: the Envoy flies to the race world for real; otherwise it waits nearby and asks again later
                if (FirstStory.getStage() == FirstStory.S_RACE) FirstEnvoy.startRacing(FirstStory.getRaceTarget());
                else FirstEnvoy.goIdle();
            }
        });

        d.node("hail").fleetInfo(f).colored("You're being hailed by the " + f.getName() + ".", GOLD);
        d.node("hail").choice("Open a comm link", "c0");
        d.node("hail").choice("Ignore it", "cIgnore");

        d.node("cIgnore")
            .say("The hail keeps coming at exactly the same interval, with the patience of something that has waited a very "
                + "long time. In the end you answer it.");
        d.node("cIgnore").choice("Open a comm link", "c0");

        // Turned down before: the offer again, in one line
        if (FirstStory.mem().contains(K_DECLINED)) {
            FirstDialogue.Node again = d.node("c0").person(FirstStory.getPathfinder());
            if (target != null) {
                int ly = Math.max(1, Math.round(com.fs.starfarer.api.util.Misc.getDistanceLY(
                    Global.getSector().getPlayerFleet().getLocationInHyperspace(), target.getLocationInHyperspace())));
                again.pf("Surveyor. " + target.getName() + ", " + aOrAn(FirstStory.worldKind(target)) + " in the "
                    + FirstStory.systemName(target) + " system, " + ly + " light-years out, and nobody has stood on it. Race me there?");
                again.choice("\"You're on.\"", "cYes").run(new Runnable() {
                    public void run() { FirstStory.startRace(target); }
                });
            } else {
                again.pf("Surveyor. The offer stands, whenever you're ready.");
            }
            again.choice("\"Not now.\"", "cNo");
        } else {
        d.node("c0").person(FirstStory.getPathfinder())
            .say("The officer on the screen wears a Domain survey uniform, mended so many times there is little of the "
                + "original left. Behind " + FirstStory.himHer() + ", a row of cryo pods stands open, frost on the deck.")
            .pf("Pathfinder " + FirstStory.getPathfinder().getName().getLast() + ", Domain Pathfinder Corps. You're the "
                + "surveyor from " + first() + ".")
            .pf("Four hundred and twelve worlds, and we were first on every one. Then you. There's a protocol for being "
                + "second. I've read it now. It says: ask how.");
        d.node("c0").choice("\"I flew there and surveyed it. That's all there is to it.\"", "c1a");
        d.node("c0").choice("\"Luck.\"", "c1b");
        d.node("c0").choice("\"Why does it matter who gets there first?\"", "c1c");

        d.node("c1a").pf("That's what everyone says, right before they're first.");
        d.node("c1b").pf("We don't believe in luck. We believe in charts.");
        d.node("c1c")
            .pf("Whoever goes first meets whatever is waiting there. The Corps went first so no colony ship ever had to.")
            .pf("That's all it ever was. Somebody goes first, so nobody arrives alone.");

        for (String id : new String[] {"c1a", "c1b", "c1c"}) {
            FirstDialogue.Node n = d.node(id);
            if (target != null) {
                int ly = Math.max(1, Math.round(com.fs.starfarer.api.util.Misc.getDistanceLY(
                    Global.getSector().getPlayerFleet().getLocationInHyperspace(), target.getLocationInHyperspace())));
                n.pf("So here's what I propose. There's a world called " + target.getName() + ", " + aOrAn(FirstStory.worldKind(target))
                    + " in the " + FirstStory.systemName(target) + " system, about " + ly + " light-years from here. "
                    + "As far as our charts know, nobody has ever stood on it.")
                 .pf("We leave now, together. Whoever makes orbit first holds primacy. If it's you, I'll know it wasn't luck.");
                n.choice("\"You're on.\"", "cYes").run(new Runnable() {
                    public void run() { FirstStory.startRace(target); }
                });
            }
            n.choice("\"Not now.\"", "cNo");
        }
        }

        d.node("cYes")
            .pf("Good. Burn well, surveyor.")
            .say("The comm link closes. The Envoy's drives flare, and it turns for the jump point without another word.");
        d.node("cNo").onEnter(new Runnable() {
            public void run() { FirstStory.mem().set(K_DECLINED, true); }
        }).pf("Then we'll wait. We're good at waiting.");
        return d;
    }

    private static String aOrAn(String word) {
        if (word == null || word.length() == 0) return "a world";
        char c = Character.toLowerCase(word.charAt(0));
        return ("aeiou".indexOf(c) >= 0 ? "an " : "a ") + word;
    }

    // ---- 2. after the race: the Ledger

    private static FirstDialogue ledger(final CampaignFleetAPI f) {
        final FirstDialogue d = new FirstDialogue("hail", "Cut the comm link");
        final boolean won = "won".equals(FirstStory.getRaceResult());
        PlanetAPI t = FirstStory.getRaceTarget();
        final String target = t == null ? "that world" : t.getName();
        final PlanetAPI other = FirstStory.chooseOtherPlanet();

        d.onEnd(new Runnable() {
            public void run() {
                if (FirstStory.getStage() == FirstStory.S_OTHER) FirstEnvoy.escort(); // it waits over that world
                else if (FirstStory.isOver()) FirstEnvoy.goHome();
                else FirstEnvoy.talkInterrupted();
            }
        });

        hail(d, f, "l0");
        FirstDialogue.Node l0 = d.node("l0").person(FirstStory.getPathfinder());
        if (won) {
            l0.pf("You made orbit " + margin(FirstStory.raceMargin()) + " ahead of us. I watched your drive plume the whole way in.")
              .pf("Four hundred and twelve worlds. Then you, twice. It wasn't luck.");
        } else {
            float late = FirstStory.raceMargin();
            if (late >= 60f) {
                l0.pf("We made orbit months before you did. We waited. We're good at waiting.");
            } else if (late >= 14f) {
                l0.pf("We made orbit weeks before you did. We kept the channel open the whole time.");
            } else {
                l0.pf("We made orbit " + margin(late) + " before you did.");
            }
            l0.pf("It felt the way it has always felt. I thought it would feel better than it did.");
        }
        l0.pf("I want to show you something. Nobody outside the Corps has ever seen it.")
          .say("A file comes over the link: the Ledger. Four hundred and fourteen entries now. " + first() + " is marked "
              + "CONTESTED. " + target + " is marked " + (won ? "CONTESTED" : "HELD") + ".");

        if (other == null) {
            // Nowhere in the sector fits the oldest entry (should not happen): the story closes quietly.
            l0.pf("That's all of it. Thank you for the race, surveyor.");
            l0.choice("Cut the comm link", null).run(new Runnable() {
                public void run() { FirstStory.finish("none"); }
            });
            return d;
        }

        final String otherName = other.getName();
        final String otherSys = FirstStory.systemName(other);
        // Two short parts: the race and the Ledger, then its oldest entry
        l0.choice("Scroll to the top of the Ledger", "l0b");
        FirstDialogue.Node l0b = d.node("l0b").person(FirstStory.getPathfinder());
        l0b.say("At the very top, in a format so old your systems have to guess at it, is an entry nobody has touched since "
              + "it was written. A world in the " + otherSys + " system: " + otherName + ". Primacy: NOT HELD.")
          .pf("That entry is older than me. Older than the Collapse. The first crew the Corps ever sent landed there, came "
              + "back up, and wrote that. Then they wrote a rule: no Pathfinder goes back.")
          .pf("We have never broken a rule. But you're not a Pathfinder.");
        l0b.choice("\"What did they find?\"", "l1a");
        l0b.choice("\"You want me to go and look.\"", "l1b");

        d.node("l1a").pf("It doesn't say. I think that was the point. I think they couldn't bring themselves to write it down.");
        d.node("l1b").pf("I want a witness who isn't one of us. If we were never first, I'd like to hear it from someone with "
            + "no reason to lie about it.");
        for (String id : new String[] {"l1a", "l1b"}) {
            d.node(id).pf("We'll come with you as far as orbit. When you get to " + otherName + ", we'll be up there "
                + "waiting. We won't go down. Nobody from the Corps goes back.");
            d.node(id).choice("\"I'll go and see.\"", "l2").run(new Runnable() {
                public void run() {
                    if (!FirstStory.placeUnknown()) FirstStory.finish("none");
                }
            });
        }
        d.node("l2")
            .say("The comm link stays open a moment longer than it needs to. The Envoy holds its position, waiting for "
                + "you to set out.");
        return d;
    }

    // ---- 3. the answer

    private static FirstDialogue answer(final CampaignFleetAPI f) {
        final FirstDialogue d = new FirstDialogue("hail", "Cut the comm link");
        PlanetAPI o = FirstStory.getOtherPlanet();
        final String other = o == null ? "that world" : o.getName();

        d.onEnd(new Runnable() {
            public void run() {
                if (FirstStory.isOver()) FirstEnvoy.goHome(); // it flies back to the relay instead of vanishing
                else FirstEnvoy.talkInterrupted();
            }
        });

        hail(d, f, "a0");
        d.node("a0").person(FirstStory.getPathfinder())
            .pf("We watched your shuttle go down and come back up. We didn't come any closer. Rules.")
            .pf("Well?");
        d.node("a0").choice("\"Someone was there before you. Before all of us. It keeps a ledger too, and you're in it.\"", "aT");
        d.node("a0").choice("\"There's nothing down there. Just rock.\"", "aF");
        d.node("a0").choice("\"Come down with me. See it for yourself.\"", "aW");

        // the truth
        d.node("aT")
            .say("For a long time " + FirstStory.heShe() + " doesn't say anything.")
            .pf("Then the first crew didn't fail. They were... counted.")
            .pf("Four hundred and fourteen worlds, and we were never first. Someone was always there, keeping track.")
            .pf("Do you know what that means? Nobody ever arrived alone. Not even us.")
            .pf("The Corps is finished. I'm going to wake the others and tell them. We won't need the charts any more. "
                + "You should have them.")
            .say("The charts come over the link: every world the Corps ever held, and, at the very end, one entry marked by "
                + "hand. The best of them. Nobody ever settled it.")
            .afterLines(new Runnable() {
                public void run() {
                    List<PlanetAPI> worlds = FirstStory.chartBestWorlds(FirstStory.CHARTED_WORLDS);
                    TextPanelAPI t = text(d);
                    if (t != null) {
                        t.setFontSmallInsignia();
                        for (PlanetAPI p : worlds) {
                            t.addParagraph("Full survey data: " + p.getName() + ", " + FirstStory.worldKind(p)
                                + ", " + FirstStory.systemName(p) + " system", p.getSpec().getIconColor());
                            // the Corps' hand-written note: something on that world nobody else has charted
                            String extra = roguePlanets.RoguePlanetsModPlugin.addRandomApplicableCondition(p, FirstStory.random);
                            if (extra != null && Global.getSettings().getMarketConditionSpec(extra) != null) {
                                t.addParagraph("Corps field note: " + Global.getSettings().getMarketConditionSpec(extra).getName(),
                                    Misc.getHighlightColor());
                            }
                        }
                        if (worlds.isEmpty()) t.addParagraph("The world they marked has already been surveyed.", Misc.getGrayColor());
                        t.setFontInsignia();
                    }
                    // and survey data from the Corps' archive, to sell or keep: 2 Class V and 2 Class IV (about the
                    // same value as the old 1/2/3/4/5 spread, in two lines of text instead of five)
                    Global.getSector().getPlayerFleet().getCargo().addCommodity(Commodities.SURVEY_DATA_5, 2);
                    Global.getSector().getPlayerFleet().getCargo().addCommodity(Commodities.SURVEY_DATA_4, 2);
                    if (t != null) {
                        AddRemoveCommodity.addCommodityGainText(Commodities.SURVEY_DATA_5, 2, t);
                        AddRemoveCommodity.addCommodityGainText(Commodities.SURVEY_DATA_4, 2, t);
                    }
                    FirstStory.finish("truth");
                }
            });

        // a kind lie
        d.node("aF")
            .say(cap(FirstStory.heShe()) + " looks at you for a long moment. You can see that " + FirstStory.heShe()
                + " doesn't believe you, and you can see " + FirstStory.himHer() + " decide to anyway.")
            .pf("Then the Ledger stands. Thank you.")
            .pf("Pathfinders pay their debts. Take the Precedent; the Corps has other hulls. Her drive field is the best "
                + "we ever built. Someone out here should know what we know, and keep going.")
            .afterLines(new Runnable() {
                public void run() {
                    // A pristine Apogee with a built-in (s-mod) Augmented Drive Field: a cruiser plus about one story
                    // point of value, to match the other two endings.
                    String id = Global.getSettings().doesVariantExist("apogee_Balanced") ? "apogee_Balanced" : "apogee_Hull";
                    ShipVariantAPI v = Global.getSettings().getVariant(id).clone();
                    v.setSource(VariantSource.REFIT);
                    if (Global.getSettings().getHullModSpec(HullMods.AUGMENTEDENGINES) != null) {
                        v.removeMod(HullMods.AUGMENTEDENGINES);
                        v.addPermaMod(HullMods.AUGMENTEDENGINES, true);
                    }
                    FleetMemberAPI m = Global.getFactory().createFleetMember(FleetMemberType.SHIP, v);
                    m.setShipName("Precedent");
                    Global.getSector().getPlayerFleet().getFleetData().addFleetMember(m);
                    m.getRepairTracker().setCR(m.getRepairTracker().getMaxCR());
                    if (text(d) != null) AddRemoveCommodity.addFleetMemberGainText(m, text(d));
                    FirstStory.finish("faith");
                }
            });

        // go together
        d.node("aW")
            .say("The Envoy follows your shuttle down. " + FirstStory.pfName() + " stands in front of the marker for a long "
                + "time. Then " + FirstStory.heShe() + " kneels and sets a small Pathfinder beacon on the rock beside it.")
            .voice("Pathfinder beacon", "Domain Pathfinder Corps. World " + other + ". Primacy: SECOND. Witnessed.", GOLD)
            .colored("As you watch, the old marker cuts two new rows.", PALE)
            .pf("Second. I can live with second.")
            .pf("Go well, surveyor. You'll be first somewhere, someday. When you are, leave a light on.")
            .afterLines(new Runnable() {
                public void run() {
                    Global.getSector().getPlayerStats().addStoryPoints(1, text(d), false);
                    FirstStory.finish("witness");
                }
            });
        return d;
    }

    private static String cap(String s) {
        return s == null || s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
