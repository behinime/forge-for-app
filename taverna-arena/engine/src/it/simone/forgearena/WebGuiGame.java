package it.simone.forgearena;

import com.google.common.collect.Multiset;
import com.google.gson.*;
import forge.LobbyPlayer;
import forge.card.MagicColor;
import forge.deck.CardPool;
import forge.game.GameEntityView;
import forge.game.GameView;
import forge.game.card.CardView;
import forge.game.card.CounterType;
import forge.game.combat.CombatView;
import forge.game.phase.PhaseType;
import forge.game.player.DelayedReveal;
import forge.game.player.IHasIcon;
import forge.game.player.PlayerView;
import forge.game.spellability.SpellAbilityView;
import forge.game.spellability.StackItemView;
import forge.game.zone.ZoneType;
import forge.gamemodes.match.AbstractGuiGame;
import forge.interfaces.IGameController;
import forge.item.PaperCard;
import forge.localinstance.skin.FSkinProp;
import forge.trackable.TrackableCollection;
import forge.util.FSerializableFunction;
import forge.util.ITriggerEvent;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Forge match UI that lives in a web page. The engine state is pushed as JSON snapshots;
 * the page sends back taps and answers. Questions that Forge asks synchronously
 * (choices, confirmations, orderings...) block the game thread until the page answers.
 */
public class WebGuiGame extends AbstractGuiGame {
    public interface Transport { void send(String json); }

    private static final ITriggerEvent TAP = new ITriggerEvent() {
        public int getButton() { return 1; }
        public int getX() { return 0; }
        public int getY() { return 0; }
    };

    private static final ITriggerEvent RIGHT = new ITriggerEvent() {
        public int getButton() { return 3; }
        public int getX() { return 0; }
        public int getY() { return 0; }
    };

    private final Transport out;
    private final Map<Integer, CompletableFuture<JsonElement>> pending = new ConcurrentHashMap<>();
    private final AtomicInteger seq = new AtomicInteger();
    private final Map<Integer, CardView> cardsById = new ConcurrentHashMap<>();
    private final Map<Integer, PlayerView> playersById = new ConcurrentHashMap<>();
    private final Map<Integer, StackItemView> stackById = new ConcurrentHashMap<>();
    private final ScheduledExecutorService pusher = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "arena-push"); t.setDaemon(true); return t; });
    private volatile boolean dirty = false;
    private volatile PlayerView me;
    private volatile String prompt = "";
    private volatile int promptCard = -1;
    private volatile String[] buttons = {"", "", "0", "0"};
    private volatile boolean undoAvail = false;
    /** Phases where the engine should stop and give the human priority with an empty stack. */
    private final Set<String> stopsMine = new HashSet<>(Arrays.asList("MAIN1", "COMBAT_DECLARE_BLOCKERS", "COMBAT_FIRST_STRIKE_DAMAGE", "MAIN2"));
    private final Set<String> stopsOpp = new HashSet<>(Arrays.asList("COMBAT_BEGIN", "COMBAT_DECLARE_ATTACKERS", "COMBAT_DECLARE_BLOCKERS", "COMBAT_FIRST_STRIKE_DAMAGE", "END_OF_TURN"));
    private volatile boolean over = false;

    public WebGuiGame(Transport out) { this.out = out; }

    /** Behave like Forge's mobile port: mana abilities are picked automatically while paying,
     *  confirmations come with their card. */
    @Override public boolean isLibgdxPort() { return true; }
    /** Spells and abilities on the stack are targeted by tapping them on the stack. */
    @Override public boolean canPickStackTargets() { return true; }

    // ------------------------------------------------------------------ outgoing
    private volatile boolean muted = false, conceding = false;
    private void send(JsonObject o) { if (!muted) out.send(o.toString()); }

    private volatile Thread building;
    private void markDirty() {
        // the snapshot itself can make Forge fire update events (getAllPossibleAbilities on a face-down card): ignore them
        if (building == Thread.currentThread()) return;
        if (dirty) return;
        dirty = true;
        try { pusher.schedule(this::pushState, 40, TimeUnit.MILLISECONDS); } catch (java.util.concurrent.RejectedExecutionException ignored) { dirty = false; }
    }

    /** Thrown into a game thread that asks a question after the game was abandoned, so the thread unwinds
     *  instead of looping (e.g. a library search re-asking "cancel the search?" forever). */
    public static final class Abandoned extends RuntimeException {
        public Abandoned() { super("game abandoned", null, false, false); }
    }
    private volatile Thread concedeThread;

    /** Stops this game's helper threads a little later (the last state push still goes out). */
    private void shutdownLater() {
        try { pusher.schedule(() -> { pusher.shutdown(); input.shutdown(); }, 3, TimeUnit.SECONDS); } catch (Throwable ignored) { }
    }

    public void pushState() {
        dirty = false;
        building = Thread.currentThread();
        JsonObject snap;
        try { snap = snapshot(); } catch (Throwable t) { building = null; sendError(t); return; }
        building = null;
        send(snap);
    }

    void sendError(Throwable t) {
        JsonObject o = new JsonObject();
        o.addProperty("t", "error");
        java.io.StringWriter sw = new java.io.StringWriter();
        t.printStackTrace(new java.io.PrintWriter(sw));
        o.addProperty("msg", sw.toString());
        send(o);
    }

    /** Prompts that take card taps but do not mark their cards for the GUI (London mulligan, convoke/improvise). */
    private forge.gamemodes.match.input.Input curInput;
    private forge.player.PlayerControllerHuman curPc;
    private void readInput() {
        curInput = null; curPc = null;
        try {
            IGameController gc = getGameController();
            if (gc instanceof forge.player.PlayerControllerHuman pc) { curPc = pc; curInput = pc.getInputProxy().getInput(); }
        } catch (Throwable ignored) { }
    }
    private static java.lang.reflect.Field TARGETS_F, EFFECT_F;
    private boolean[] extraMarks(CardView c) {
        boolean sel = false, hi = false;
        try {
            if (curInput instanceof forge.gamemodes.match.input.InputLondonMulligan lm) {
                sel = c.getZone() == ZoneType.Hand && c.getController() != null && me != null && c.getController().getId() == me.getId();
                for (forge.game.card.Card k : lm.getSelectedCards()) if (k.getId() == c.getId()) hi = true;
            } else if (curInput instanceof forge.gamemodes.match.input.InputAttack || curInput instanceof forge.gamemodes.match.input.InputBlock) {
                forge.game.combat.Combat cb = curPc.getGame().getCombat();
                if (isActionable(c)) sel = true;
                if (cb != null) {
                    if (curInput instanceof forge.gamemodes.match.input.InputAttack) {
                        for (forge.game.GameEntity d : cb.getDefenders()) if (d instanceof forge.game.card.Card dc && dc.getId() == c.getId()) sel = true;
                    } else {
                        for (forge.game.card.Card a : cb.getAttackers()) if (a.getId() == c.getId()) sel = true;
                    }
                }
            } else if (curInput instanceof forge.gamemodes.match.input.InputSelectTargets ist) {
                if (TARGETS_F == null) { TARGETS_F = forge.gamemodes.match.input.InputSelectTargets.class.getDeclaredField("targets"); TARGETS_F.setAccessible(true); }
                for (Object o : (java.util.Collection<?>) TARGETS_F.get(ist)) if (o instanceof forge.game.card.Card k && k.getId() == c.getId()) hi = true;
            } else if (curInput instanceof forge.player.HumanCostDecision.InputSelectCardToRemoveCounter rc) {
                forge.game.card.Card real = curPc.getCard(c);
                if (real != null && rc.getActivateAction(real) != null) sel = true;
            } else if (curInput instanceof forge.gamemodes.match.input.InputSelectCardsForConvokeOrImprovise cv) {
                forge.game.card.Card real = curPc.getCard(c);
                if (real != null) {
                    if (cv.getActivateAction(real) != null) sel = true;
                    for (forge.game.card.Card k : cv.getConvokeMap().keySet()) if (k.getId() == c.getId()) { hi = true; sel = true; }
                }
            }
        } catch (Throwable ignored) { }
        return new boolean[]{sel, hi};
    }

    private JsonObject snapshot() {
        readInput();
        GameView g = getGameView();
        JsonObject s = new JsonObject();
        s.addProperty("t", "state");
        if (g == null) return s;
        s.addProperty("turn", g.getTurn());
        s.addProperty("phase", g.getPhase() == null ? "" : g.getPhase().name());
        s.addProperty("active", g.getPlayerTurn() == null ? -1 : g.getPlayerTurn().getId());
        s.addProperty("me", me == null ? -1 : me.getId());
        PlayerView curP = getCurrentPlayer();
        if (curP != null && !isLocalPlayer(curP)) curP = null;
        s.addProperty("ctl", curP == null ? -1 : curP.getId());
        s.addProperty("over", g.isGameOver());
        if (g.isGameOver()) s.addProperty("winner", String.valueOf(g.getWinningPlayerName()));
        s.addProperty("prompt", prompt);
        s.addProperty("selMax", getSelectionMax());
        s.addProperty("promptCard", promptCard);
        try { CardView pcv = promptCard >= 0 ? cardsById.get(promptCard) : null; if (pcv != null && pcv.getCurrentState() != null) { s.addProperty("pcName", pcv.getCurrentState().getName()); s.addProperty("pcTname", pcv.getCurrentState().getTranslatedName()); String pcEn = pcv.getCurrentState().getOracleText(); String pcTr = unglue(forge.util.CardTranslation.getTranslatedOracle(pcv.getCurrentState().getName()), pcEn); if (pcTr != null && !pcTr.isEmpty() && pcEn != null && !pcEn.isEmpty()) { s.addProperty("pcOrac", pcTr.replace("\\n", "\n")); s.addProperty("pcOracEn", pcEn); } } } catch (Throwable ignored) { }
        try { if (curPc != null && curPc.getGame().getDayTime() != null) s.addProperty("day", curPc.getGame().isDay() ? "day" : "night"); } catch (Throwable ignored) { }
        JsonObject b = new JsonObject();
        b.addProperty("l1", buttons[0]); b.addProperty("l2", buttons[1]);
        b.addProperty("e1", "1".equals(buttons[2])); b.addProperty("e2", "1".equals(buttons[3]));
        b.addProperty("undo", undoAvail);
        try {
            if (curInput instanceof forge.gamemodes.match.input.InputPayMana ipm) {
                if (EFFECT_F == null) { EFFECT_F = forge.gamemodes.match.input.InputPayMana.class.getDeclaredField("effect"); EFFECT_F.setAccessible(true); }
                if (EFFECT_F.getBoolean(ipm)) b.addProperty("optPay", true);
                java.lang.reflect.Field spf = forge.gamemodes.match.input.InputPayMana.class.getDeclaredField("saPaidFor"); spf.setAccessible(true);
                Object spa = spf.get(ipm);
                // Forge's automatic payment drops the creature chosen for emerge/offering: pay by tapping lands instead
                if (spa instanceof forge.game.spellability.SpellAbility sp && (sp.isEmerge() || sp.isOffering())) { b.addProperty("e1", false); b.addProperty("noAuto", true); }
            }
        } catch (Throwable ignored) { }
        s.add("buttons", b);
        CombatView combat = g.getCombat();
        JsonArray ps = new JsonArray();
        for (PlayerView p : g.getPlayers()) {
            playersById.put(p.getId(), p);
            JsonObject j = new JsonObject();
            j.addProperty("id", p.getId());
            j.addProperty("name", p.getName());
            j.addProperty("ai", p.isAI());
            j.addProperty("life", p.getLife());
            j.addProperty("prio", p.getHasPriority());
            j.addProperty("lost", p.getHasLost());
            boolean psel = isSelectable(p);
            try {
                if (curInput instanceof forge.gamemodes.match.input.InputAttack && me != null && p.getId() != me.getId()) psel = true;
                if (curInput instanceof forge.gamemodes.match.input.InputPayMana && me != null && p.getId() == me.getId() && prompt.toLowerCase().contains("phyrex")) psel = true;
            } catch (Throwable ignored) { }
            j.addProperty("sel", psel);
            j.addProperty("hi", isHighlighted(p));
            j.addProperty("lib", p.getZoneSize(ZoneType.Library));
            j.addProperty("handN", p.getZoneSize(ZoneType.Hand));
            j.addProperty("lands", p.getNumLandThisTurn());
            JsonObject mana = new JsonObject();
            String[] k = {"W", "U", "B", "R", "G", "C"};
            byte[] cols = {MagicColor.WHITE, MagicColor.BLUE, MagicColor.BLACK, MagicColor.RED, MagicColor.GREEN, (byte) forge.card.mana.ManaAtom.COLORLESS};
            for (int i = 0; i < 6; i++) { int n = p.getMana(cols[i]); if (n > 0) mana.addProperty(k[i], n); }
            j.add("mana", mana);
            j.add("counters", counters(p.getCounters()));
            // library cards the player may see or play (Future Sight, Bolas's Citadel, Experimental Frenzy...)
            JsonArray lib = new JsonArray();
            try {
                Iterable<CardView> lc = p.getCards(ZoneType.Library);
                if (lc != null) {
                    int i = 0;
                    for (CardView c : lc) {
                        boolean show = isActionable(c) || isSelectable(c) || (i == 0 && mayView(c));
                        if (show) lib.add(card(c, null, true));
                        if (++i > 200) break;
                    }
                }
            } catch (Throwable ignored) { }
            j.add("library", lib);
            JsonObject cd = new JsonObject();
            for (PlayerView opp : g.getPlayers()) {
                if (opp == p || opp.getCommanders() == null) continue;
                for (CardView c : opp.getCommanders()) { int d = p.getCommanderDamage(c); if (d > 0) cd.addProperty(c.getName(), d); }
            }
            j.add("cmdDamage", cd);
            if ((me != null && p.getId() == me.getId()) || (curP != null && me != null && curP.getId() != me.getId() && p.getId() == curP.getId())) j.add("hand", cards(p.getHand(), combat, true));
            else { JsonArray h = new JsonArray(); if (p.getHand() != null) for (CardView c : p.getHand()) { boolean v = false; try { v = mayView(c); } catch (Throwable ignored) { } h.add(card(c, combat, v)); } j.add("hand", h); }
            j.add("battlefield", cards(p.getBattlefield(), combat, true));
            j.add("graveyard", cards(p.getGraveyard(), combat, true));
            j.add("exile", cards(p.getExile(), combat, true));
            j.add("command", cards(p.getCommand(), combat, true));
            ps.add(j);
        }
        s.add("players", ps);
        JsonArray st = new JsonArray();
        if (g.getStack() != null) for (StackItemView si : g.getStack()) {
            stackById.put(si.getId(), si);
            JsonObject j = new JsonObject();
            j.addProperty("id", si.getId());
            j.addProperty("text", si.getText());
            j.addProperty("ability", si.isAbility());
            j.addProperty("trigger", si.isTrigger());
            j.addProperty("by", si.getActivatingPlayer() == null ? -1 : si.getActivatingPlayer().getId());
            if (si.getSourceCard() != null) j.add("src", card(si.getSourceCard(), null, true));
            JsonArray tg = new JsonArray();
            if (si.getTargetCards() != null) for (CardView c : si.getTargetCards()) tg.add(c.getId());
            j.add("tc", tg);
            JsonArray tp = new JsonArray();
            if (si.getTargetPlayers() != null) for (PlayerView p : si.getTargetPlayers()) tp.add(p.getId());
            j.add("tp", tp);
            JsonArray ts = new JsonArray();
            try { if (si.getTargetStackItems() != null) for (StackItemView o : si.getTargetStackItems()) ts.add(o.getId()); } catch (Throwable ignored) { }
            j.add("ts", ts);
            j.addProperty("sel", isSelectable(si));
            st.add(j);
        }
        s.add("stack", st);
        return s;
    }

    private static JsonObject counters(Multiset<CounterType> m) {
        JsonObject o = new JsonObject();
        if (m != null) for (Multiset.Entry<CounterType> e : m.entrySet()) o.addProperty(e.getElement().getName(), e.getCount());
        return o;
    }

    private JsonArray cards(Iterable<CardView> cs, CombatView combat, boolean visible) {
        JsonArray a = new JsonArray();
        if (cs != null) for (CardView c : cs) a.add(card(c, combat, visible));
        return a;
    }

    JsonObject card(CardView c, CombatView combat, boolean visible) {
        cardsById.put(c.getId(), c);
        JsonObject j = new JsonObject();
        j.addProperty("id", c.getId());
        boolean see = visible && !c.isFaceDown() || (c.isFaceDown() && mayView(c));
        if (visible && c.isFaceDown() && !mayView(c)) see = false;
        j.addProperty("hidden", !see);
        boolean faceDownSeen = false;
        if (see) {
            CardView.CardStateView st = c.getCurrentState();
            boolean mineCtl = me != null && c.getController() != null && c.getController().getId() == me.getId();
            boolean onBf = c.getZone() == ZoneType.Battlefield;
            CardView.CardStateView fdState = null;
            if (c.isFaceDown() && c.getAlternateState() != null && mayView(c) && (mineCtl || c.getZone() == ZoneType.Exile)) { fdState = st; st = c.getAlternateState(); faceDownSeen = true; }
            else if (c.isFaceDown()) { j.addProperty("facedown", true); j.addProperty("fdHidden", true); }
            CardView.CardStateView ss = fdState != null ? fdState : st;
            j.addProperty("name", st.getName());
            j.addProperty("tname", j.has("fdHidden") ? "Carta coperta" : st.getTranslatedName());
            if (!j.has("fdHidden")) j.addProperty("set", st.getSetCode());
            j.addProperty("cost", st.getManaCost() == null || st.getManaCost().isNoCost() ? "" : st.getManaCost().toString());
            j.addProperty("type", ss.getType() == null ? "" : ss.getType().toString());
            String txt = String.valueOf(c.getText()).replaceAll("(?s)\\s*Non ability features:.*$", "").replaceAll("(?m)^\\s*Remembered:.*(\\r?\\n)?", "").trim();
            if (txt.isEmpty() && st.getOracleText() != null && !j.has("fdHidden")) txt = st.getOracleText();
            try {
                String tr = unglue(forge.util.CardTranslation.getTranslatedOracle(st.getName()), st.getOracleText());
                String en = st.getOracleText();
                if (tr != null && !tr.isEmpty() && !j.has("fdHidden")) {
                    if (en != null && !en.isEmpty() && txt.contains(en.trim())) txt = txt.replace(en.trim(), tr.replace("\\n", "\n"));
                    else if (en != null && !en.isEmpty() && txt.replaceAll("\\s+", " ").contains(en.trim().replaceAll("\\s+", " "))) txt = txt.replaceAll("\\s+", " ").replace(en.trim().replaceAll("\\s+", " "), tr.replace("\\n", "\n"));
                    else if (txt.isEmpty()) txt = tr.replace("\\n", "\n");
                    j.addProperty("orac", tr.replace("\\n", "\n"));
                    if (en != null && !en.isEmpty()) j.addProperty("oracEn", en);
                    // old one-paragraph modal texts ("Scegli due X; oppure Y"): Forge's shared cache can mix them up between cards
                    if (tr.contains("; oppure") && !c.isFaceDown()) txt = tr.replace("\\n", "\n");
                }
                else if (txt.contains("; oppure") && en != null && !en.isEmpty() && !j.has("fdHidden")) txt = en; // no Italian text: Forge's shared cache may hold another card's translation
                String tt = forge.util.CardTranslation.getTranslatedType(st.getName(), "");
                if (tt != null && !tt.isEmpty() && !j.has("fdHidden")) j.addProperty("ttype", tt);
            } catch (Throwable ignored) { }
            try {
                if (st.getName() != null && st.getName().startsWith("Emblem — ")) {
                    String et = forge.util.CardTranslation.getEmblemText(st.getName());
                    if (et != null) { txt = et; j.addProperty("orac", et); }
                }
            } catch (Throwable ignored) { }
            txt = txt.replaceAll("(?:\\r?\\n)+[^\\r\\n]+ \\(\\d+\\)\\s*$", ""); // remembered-object line ("Name (id)")
            txt = txt.replace("Tu's Commander", "Comandante tuo").replace("IA's Commander", "Comandante dell'IA");
            j.addProperty("text", txt);
            if (ss.isCreature()) { j.addProperty("pow", ss.getPower()); j.addProperty("tou", ss.getToughness()); }
            if (ss.isPlaneswalker()) j.addProperty("loy", ss.getLoyalty());
            j.addProperty("land", ss.isLand());
            j.addProperty("creature", ss.isCreature());
            j.addProperty("artifact", ss.isArtifact());
            j.addProperty("enchant", ss.isEnchantment());
            j.addProperty("pw", ss.isPlaneswalker());
            j.addProperty("color", ss.getColors() == null ? "" : ss.getColors().toString());
            if (c.isDoubleFacedCard()) j.addProperty("dfc", true);
            if (faceDownSeen) j.addProperty("facedown", true);
            try {
                forge.card.CardStateName sn = c.getCurrentState().getState();
                if (!faceDownSeen && (sn == forge.card.CardStateName.Backside || sn == forge.card.CardStateName.Meld)) j.addProperty("backFace", true);
                CardView.CardStateView alt = c.getAlternateState();
                if (!faceDownSeen && alt != null && !c.isFaceDown() && alt.getName() != null && !alt.getName().isEmpty() && !alt.getName().equals(st.getName())) {
                    JsonObject a = new JsonObject();
                    a.addProperty("name", alt.getName()); a.addProperty("tname", alt.getTranslatedName());
                    a.addProperty("type", alt.getType() == null ? "" : alt.getType().toString());
                    a.addProperty("text", alt.getOracleText() == null ? "" : alt.getOracleText());
                    j.add("alt", a);
                }
                if (c.getNamedCard() != null && !c.getNamedCard().isEmpty()) j.addProperty("named", String.join(", ", c.getNamedCard()));
                if (c.getChosenType() != null && !c.getChosenType().isEmpty()) j.addProperty("chosenType", c.getChosenType());
                if (c.getChosenColors() != null && !c.getChosenColors().isEmpty()) j.addProperty("chosenColors", String.join(", ", c.getChosenColors()));
            } catch (Throwable ignored) { }
        }
        j.addProperty("tapped", c.isTapped());
        if (c.isPhasedOut()) j.addProperty("phased", true);
        j.addProperty("sick", c.isSick());
        j.addProperty("token", c.isToken());
        boolean ring = "The Ring".equals(c.getName());
        if (!ring && ((c.isImmutable() && !c.isEmblem()) || c.getZone() == ZoneType.Command && !c.isCommander() && !c.isEmblem() && c.getCurrentState() != null && c.getCurrentState().getType().isEmpty())) j.addProperty("effect", true);
        if (ring) j.addProperty("ring", true);
        try { if (c.isRingBearer()) j.addProperty("ringBearer", true); } catch (Throwable ignored) { }
        try { String room = c.getCurrentRoom(); if (room != null && !room.isEmpty()) j.addProperty("room", room); } catch (Throwable ignored) { }
        j.addProperty("cmdr", c.isCommander());
        j.addProperty("dmg", c.getDamage());
        j.add("counters", counters(c.getCounters()));
        if (c.getAttachedTo() != null) j.addProperty("attachedTo", c.getAttachedTo().getId());
        if (combat != null) {
            if (combat.isAttacking(c)) j.addProperty("att", true);
            if (combat.isBlocking(c)) j.addProperty("blk", true);
        } else {
            if (c.isAttacking()) j.addProperty("att", true);
            if (c.isBlocking()) j.addProperty("blk", true);
        }
        boolean[] x = extraMarks(c);
        boolean combatInput = curInput instanceof forge.gamemodes.match.input.InputAttack || curInput instanceof forge.gamemodes.match.input.InputBlock;
        boolean staleSel = (curInput instanceof forge.gamemodes.match.input.InputPayMana || curInput instanceof forge.gamemodes.match.input.InputPassPriority)
                && c.getZone() != null && c.getZone() != ZoneType.Battlefield && c.getZone() != ZoneType.Hand;
        j.addProperty("sel", (isSelectable(c) && !staleSel) || x[0]);
        boolean paying = curInput instanceof forge.gamemodes.match.input.InputPayMana;
        boolean actZ = false;
        if (!isActionable(c) && curPc != null && curInput instanceof forge.gamemodes.match.input.InputPassPriority && (c.getZone() == ZoneType.Graveyard || c.getZone() == ZoneType.Exile) && !c.isFaceDown()) {
            // Forge's actionable scan skips graveyard cards cast by a static alternative cost (Scourge of Nel Toth)
            try {
                forge.game.card.Card real = curPc.getCard(c);
                if (real != null && real.getZone() != null && real.getZone().getPlayer() == curPc.getPlayer())
                    for (forge.game.spellability.SpellAbility sa : real.getAllPossibleAbilities(curPc.getPlayer(), true)) if (sa.isSpell()) { actZ = true; break; }
            } catch (Throwable t) { /* best effort */ }
        }
        j.addProperty("act", (isActionable(c) || actZ) && !combatInput && !(paying && c.isTapped()));
        try {
            forge.game.combat.Combat cb = curPc == null ? null : curPc.getGame().getCombat();
            forge.game.card.Card real = cb == null ? null : curPc.getCard(c);
            if (real != null) {
                if (cb.isBlocking(real)) {
                    j.addProperty("blk", true);
                    JsonArray bl = new JsonArray();
                    for (forge.game.card.Card a : cb.getAttackersBlockedBy(real)) bl.add(a.getId());
                    j.add("blocks", bl);
                }
                if (cb.isAttacking(real)) {
                    j.addProperty("att", true);
                    forge.game.GameEntity d = cb.getDefenderByAttacker(real);
                    if (d instanceof forge.game.card.Card dc) { j.addProperty("attTo", dc.getId()); j.addProperty("attToName", dc.getView().getCurrentState().getTranslatedName()); }
                }
            }
        } catch (Throwable ignored) { }
        j.addProperty("auto", getActionableStrength(c) > 1);
        j.addProperty("hi", (curInput instanceof forge.gamemodes.match.input.InputSelectCardsForConvokeOrImprovise || curInput instanceof forge.player.HumanCostDecision.InputSelectCardToRemoveCounter ? false : isHighlighted(c)) || x[1]);
        return j;
    }

    // ------------------------------------------------------------------ incoming
    /** Taps run on their own thread: selecting a card can make Forge ask a question and wait for the answer,
     *  and the page's answer must still get through (Android delivers all bridge calls on one thread). */
    private final ExecutorService input = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(null, r, "arena-input", 64L << 20); t.setDaemon(true); return t; });

    /** Called by the page (any thread). */
    public void onAction(String json) {
        try {
            JsonObject a = JsonParser.parseString(json).getAsJsonObject();
            String kind = a.get("a").getAsString();
            if ("answer".equals(kind)) {
                CompletableFuture<JsonElement> f = pending.remove(a.get("q").getAsInt());
                if (f != null) f.complete(a.get("v"));
                return;
            }
            try { input.execute(() -> doAction(a, kind)); } catch (java.util.concurrent.RejectedExecutionException rex) { /* game already over */ }
        } catch (Throwable t) { sendError(t); }
    }

    private void doAction(JsonObject a, String kind) {
        try {
            if ("refresh".equals(kind)) { pushState(); return; }
            IGameController gc = getGameController();
            if (gc == null) return;
            switch (kind) {
                case "card": {
                    CardView c = cardsById.get(a.get("id").getAsInt());
                    if (c == null) break;
                    if (gc instanceof forge.player.PlayerControllerHuman pch
                            && pch.getInputProxy().getInput() instanceof forge.gamemodes.match.input.InputAttack ia
                            && ia.isBandingTap(c)) {
                        int k = showOptionDialog("Questa creatura sta attaccando. Cosa vuoi fare?", "Banda",
                                null, java.util.List.of("Ritira dall'attacco", "Scegli o forma una banda", "Annulla"), 0);
                        if (k == 0) gc.selectCard(c, null, RIGHT);
                        else if (k == 1) gc.selectCard(c, null, TAP);
                        else pushState();
                        break;
                    }
                    gc.selectCard(c, null, TAP);
                    break;
                }
                case "player": {
                    PlayerView p = playersById.get(a.get("id").getAsInt());
                    if (p != null) gc.selectPlayer(p, TAP);
                    break;
                }
                case "stack": {
                    StackItemView si = stackById.get(a.get("id").getAsInt());
                    if (si != null) gc.selectStackItem(si);
                    break;
                }
                case "ok": gc.selectButtonOk(); break;
                case "cancel": gc.selectButtonCancel(); break;
                case "mana": gc.useMana((byte) a.get("color").getAsInt()); break;
                case "undo": gc.undoLastAction(); break;
                case "endturn": {
                    if (curPc != null) curPc.autoPassUntilEndOfTurn();
                    gc.selectButtonOk();
                    break;
                }
                case "concede": concedeThread = Thread.currentThread(); conceding = true; releasePending(); gc.concede(); releasePending();
                    // the game thread may unwind without reaching finishGame (e.g. abandoned mid-search): report the loss anyway
                    try { pusher.schedule(() -> { if (!over && !muted) { over = true; JsonObject go = new JsonObject(); go.addProperty("t", "gameover"); go.addProperty("winner", "IA"); GameView gv = getGameView(); go.addProperty("turn", gv == null ? 0 : gv.getTurn()); go.addProperty("draw", false); send(go); } }, 1500, TimeUnit.MILLISECONDS); } catch (Throwable ignored) { }
                    shutdownLater(); break;
                case "alpha": gc.alphaStrike(); break;
                case "stops": {
                    stopsMine.clear(); stopsOpp.clear();
                    for (JsonElement e : a.getAsJsonArray("mine")) stopsMine.add(e.getAsString());
                    for (JsonElement e : a.getAsJsonArray("opp")) stopsOpp.add(e.getAsString());
                    break;
                }
                default: break;
            }
            markDirty();
        } catch (Throwable t) { sendError(t); }
    }

    /** Sends a question to the page and blocks until it answers. */
    private JsonElement ask(String kind, String title, JsonObject extra) {
        if (muted || conceding) { if (Thread.currentThread() == concedeThread) return JsonNull.INSTANCE; throw new Abandoned(); }
        if (over) return JsonNull.INSTANCE;
        int id = seq.incrementAndGet();
        CompletableFuture<JsonElement> f = new CompletableFuture<>();
        pending.put(id, f);
        JsonObject o = extra == null ? new JsonObject() : extra;
        o.addProperty("t", "ask");
        o.addProperty("q", id);
        o.addProperty("kind", kind);
        o.addProperty("title", title == null ? "" : title);
        pushState();
        send(o);
        try { return f.get(); }
        catch (InterruptedException | ExecutionException e) { return JsonNull.INSTANCE; }
        finally { pending.remove(id); }
    }

    /** Describes any object Forge asks to choose among. */
    private JsonObject option(Object item, String label) {
        JsonObject j = new JsonObject();
        if (item instanceof CardView) j.add("card", card((CardView) item, null, true));
        else if (item instanceof PlayerView) { j.addProperty("player", ((PlayerView) item).getId()); }
        else if (item instanceof SpellAbilityView) {
            SpellAbilityView sa = (SpellAbilityView) item;
            if (sa.getHostCard() != null) j.add("card", card(sa.getHostCard(), null, true));
            j.addProperty("sa", true);
        } else if (item != null) {
            // triggers to order and similar wrappers: show the card they come from
            for (String mn : new String[]{"getHostCard", "getSourceCard", "getCardView", "getView"}) {
                try {
                    Object h = item.getClass().getMethod(mn).invoke(item);
                    if (h instanceof forge.game.card.Card) h = ((forge.game.card.Card) h).getView();
                    if (h instanceof SpellAbilityView) h = ((SpellAbilityView) h).getHostCard();
                    if (h instanceof CardView) { j.add("card", card((CardView) h, null, true)); j.addProperty("sa", true); break; }
                } catch (Throwable ignored) { }
            }
        }
        String lab = label != null ? label : String.valueOf(item);
        try {
            forge.game.spellability.SpellAbility msa = item instanceof forge.game.spellability.SpellAbility x0 ? x0 : item instanceof SpellAbilityView sv ? findSa(sv) : null;
            if (msa instanceof forge.game.spellability.AbilitySub && msa.getParent() != null) {
                int mi = msa.getParent().getAdditionalAbilityList("Choices").indexOf(msa);
                if (mi < 0 && msa.getRootAbility() != null) mi = msa.getRootAbility().getAdditionalAbilityList("Choices").indexOf(msa);
                if (mi >= 0) j.addProperty("modeIdx", mi);
            }
            if (msa != null && msa.hasParam("ModeCost") && !lab.trim().startsWith("+")) {
                lab = "+ " + new forge.game.cost.Cost(msa.getParam("ModeCost"), false).toSimpleString() + " — " + lab;
            }
        } catch (Throwable ignored) { }
        j.addProperty("label", lab);
        return j;
    }

    /** true while a Dig-like effect that puts the rest on the BOTTOM of the library is resolving */
    private boolean digToBottom() {
        try {
            IGameController gc = getGameController();
            if (!(gc instanceof forge.player.PlayerControllerHuman pch)) return false;
            forge.game.spellability.SpellAbility sa = pch.getGame().getStack().getResolvingAbility();
            for (; sa != null; sa = sa.getSubAbility()) {
                if (sa.getApi() == forge.game.ability.ApiType.Dig && !"Library".equals(sa.getParam("DestinationZone")) && !"All".equals(sa.getParam("ChangeNum")) && (!sa.hasParam("DestinationZone2") || "Library".equals(sa.getParam("DestinationZone2"))) && !"0".equals(sa.getParam("LibraryPosition2"))) return true;
            }
        } catch (Throwable ignored) { }
        return false;
    }

    /** finds the SpellAbility (also modes / sub-abilities) behind a view, by id, on its host card or the stack */
    private forge.game.spellability.SpellAbility findSa(SpellAbilityView v) {
        try {
            IGameController gc = getGameController();
            if (!(gc instanceof forge.player.PlayerControllerHuman pch) || v.getHostCard() == null) return null;
            forge.game.Game g = pch.getGame();
            forge.game.card.Card host = g.findById(v.getHostCard().getId());
            List<forge.game.spellability.SpellAbility> todo = new ArrayList<>();
            if (host != null) for (forge.game.spellability.SpellAbility sa : host.getAllSpellAbilities()) todo.add(sa);
            for (forge.game.spellability.SpellAbilityStackInstance si : g.getStack()) todo.add(si.getSpellAbility());
            java.util.Set<forge.game.spellability.SpellAbility> seen = new java.util.HashSet<>();
            while (!todo.isEmpty()) {
                forge.game.spellability.SpellAbility sa = todo.remove(todo.size() - 1);
                if (sa == null || !seen.add(sa)) continue;
                if (sa.getId() == v.getId()) return sa;
                if (sa.getSubAbility() != null) todo.add(sa.getSubAbility());
                for (List<forge.game.spellability.AbilitySub> l : sa.getAdditionalAbilityLists().values()) todo.addAll(l);
            }
        } catch (Throwable ignored) { }
        return null;
    }

    private static List<Integer> ints(JsonElement e) {
        List<Integer> r = new ArrayList<>();
        if (e != null && e.isJsonArray()) for (JsonElement x : e.getAsJsonArray()) r.add(x.getAsInt());
        else if (e != null && e.isJsonPrimitive()) r.add(e.getAsInt());
        return r;
    }

    private <T> List<T> pick(String kind, String title, int min, int max, List<T> items, FSerializableFunction<T, String> display, JsonObject extra) {
        JsonObject o = extra == null ? new JsonObject() : extra;
        o.addProperty("min", min);
        o.addProperty("max", max);
        JsonArray arr = new JsonArray();
        for (T it : items) arr.add(option(it, display == null ? null : display.apply(it)));
        o.add("options", arr);
        JsonElement ans = ask(kind, title, o);
        List<T> r = new ArrayList<>();
        if (ans == null || ans.isJsonNull()) return null;
        for (int i : ints(ans)) if (i >= 0 && i < items.size()) r.add(items.get(i));
        return r;
    }

    // ------------------------------------------------------------------ IGuiGame
    @Override public <T> List<T> getChoices(String message, int min, int max, List<T> choices, List<T> selected, FSerializableFunction<T, String> display) {
        if (choices == null || choices.isEmpty()) return new ArrayList<>();
        if (max == 0 || (min == choices.size() && max == choices.size() && selected == null)) {
            // pure reveal or forced: still show it
        }
        List<T> r = pick("choose", message, min, max, choices, display, null);
        if (r == null) r = new ArrayList<>();
        while (r.size() < min && r.size() < choices.size()) { for (T c : choices) if (!r.contains(c)) { r.add(c); break; } }
        return r;
    }

    @Override public <T> OrderResult<T> order(String title, String top, int remMin, int remMax, List<T> source, List<T> dest, CardView ref, boolean sideboarding, boolean remember) {
        JsonObject o = new JsonObject();
        o.addProperty("top", top == null ? "" : top);
        String tl = title == null ? "" : title.toLowerCase();
        if ((tl.contains("grimorio") || tl.contains("library")) && !tl.contains("cima") && !tl.contains("top") && digToBottom()) o.addProperty("bottom", true);
        List<T> all = new ArrayList<>(source);
        if (all.isEmpty() && dest != null && !dest.isEmpty()) { all = new ArrayList<>(dest); dest = null; }
        if (all.size() > 1 && remMin == 0 && remMax == 0) {
            Set<String> labels = new HashSet<>();
            for (T it : all) labels.add(String.valueOf(it).replaceAll("\\s*\\[.*$", "").replaceAll("\\(\\d+\\)", "").trim());
            if (labels.size() == 1) {
                List<T> r0 = new ArrayList<>(all);
                if (dest != null && !dest.isEmpty()) { List<T> d = new ArrayList<>(dest); d.addAll(r0); r0 = d; }
                return new OrderResult<>(r0, false);
            }
        }
        // remMin/remMax bound how many items stay behind (-1 = no bound): Forge's many() uses them for "choose any number"
        int n = all.size();
        int selMin = remMax < 0 ? 0 : Math.max(0, n - remMax);
        int selMax = remMin < 0 ? n : Math.max(0, n - remMin);
        if (remMin == 0 && remMax == 0) { selMin = n; selMax = n; }
        List<T> r;
        if (selMin == n && selMax == n) {
            r = pick("order", title, n, n, all, null, o);
            if (r == null || r.size() != n) r = all;
        } else {
            r = pick("choose", title, selMin, selMax, all, null, o);
            if (r == null) r = new ArrayList<>(all.subList(0, Math.min(selMin, n)));
        }
        if (dest != null && !dest.isEmpty()) { List<T> d = new ArrayList<>(dest); d.addAll(r); r = d; }
        return new OrderResult<>(r, false);
    }

    @Override public GameEntityView chooseSingleEntityForEffect(String title, List<? extends GameEntityView> options, DelayedReveal reveal, boolean optional) {
        if (options == null || options.isEmpty()) return null;
        List<GameEntityView> opts = new ArrayList<>(options);
        JsonObject o = new JsonObject();
        if (reveal != null) { o.add("reveal", cards(reveal.getCards(), null, true)); }
        List<GameEntityView> r = pick("choose", title, optional ? 0 : 1, 1, opts, null, o);
        return r == null || r.isEmpty() ? null : r.get(0);
    }

    @Override public List<GameEntityView> chooseEntitiesForEffect(String title, List<? extends GameEntityView> options, int min, int max, DelayedReveal reveal) {
        List<GameEntityView> opts = new ArrayList<>(options);
        JsonObject o = new JsonObject();
        if (reveal != null) { o.add("reveal", cards(reveal.getCards(), null, true)); }
        List<GameEntityView> r = pick("choose", title, min, max, opts, null, o);
        return r == null ? new ArrayList<>() : r;
    }

    @Override public List<CardView> manipulateCardList(String title, Iterable<CardView> cards, Iterable<CardView> manipulable, ZoneType secondPile) {
        // only the cards being looked at are shown: order the ones kept on top; the rest of the list stays as it is
        List<CardView> all = new ArrayList<>();
        for (CardView c : cards) all.add(c);
        List<CardView> man = new ArrayList<>();
        for (CardView c : manipulable) man.add(c);
        if (man.isEmpty()) return all;
        List<CardView> keep = pick("choose", title + " (scegli quelle da tenere in cima)", 0, man.size(), man, null, null);
        if (keep == null) return all;
        List<CardView> top = keep.size() > 1 ? pick("order", "Ordina le carte in cima", keep.size(), keep.size(), keep, null, null) : keep;
        if (top == null || top.size() != keep.size()) top = keep;
        List<CardView> rest = new ArrayList<>(all); rest.removeAll(man);
        List<CardView> bottom = new ArrayList<>(man); bottom.removeAll(keep);
        List<CardView> r = new ArrayList<>(top); r.addAll(rest); r.addAll(bottom);
        return r;
    }

    @Override public List<PaperCard> sideboard(CardPool sideboard, CardPool main, String message) { return new ArrayList<>(); }

    @Override public Map<CardView, Integer> assignCombatDamage(CardView attacker, List<CardView> blockers, int damage, GameEntityView defender, boolean overrideOrder, boolean maySkip) {
        // default: lethal damage to each blocker in order, the rest to the last blocker or to the player (trample)
        Map<CardView, Integer> def = new LinkedHashMap<>();
        if (damage <= 0) { for (CardView b : blockers) def.put(b, 0); return def; }
        int left = damage;
        boolean trample = attacker.getCurrentState().hasTrample();
        String ot = String.valueOf(attacker.getCurrentState().getOracleText()) + " " + String.valueOf(attacker.getText());
        boolean asUnblocked = ot.contains("divided as you choose among") && divideYes;
        divideYes = false;
        if (!trample && !asUnblocked && !blockers.isEmpty()) defender = null;
        if (asUnblocked) trample = false;
        for (int i = 0; i < blockers.size(); i++) {
            CardView b = blockers.get(i);
            int lethal = lethalFor(attacker, b);
            int give = (i == blockers.size() - 1 && defender == null) ? left : Math.min(left, lethal);
            def.put(b, give); left -= give;
        }
        // banding on my side: I assign the opponent's damage, so by default none goes to me
        boolean oppAttacker = me != null && attacker.getController() != null && attacker.getController().getId() != me.getId();
        if (defender != null && oppAttacker && !blockers.isEmpty() && left > 0) { def.merge(blockers.get(blockers.size() - 1), left, Integer::sum); left = 0; }
        if (defender != null) def.put(null, left);
        else if (left > 0 && !blockers.isEmpty()) def.merge(blockers.get(blockers.size() - 1), left, Integer::sum);
        List<Object> targets = new ArrayList<>(def.keySet());
        JsonObject o = new JsonObject();
        o.addProperty("amount", damage);
        o.add("source", card(attacker, null, true));
        JsonArray arr = new JsonArray();
        for (Object t : targets) {
            JsonObject j = t == null ? option(defender, defender == null ? "" : defender.toString()) : option(t, null);
            if (t == null) { j.addProperty("label", defender instanceof PlayerView ? ((PlayerView) defender).getName() : String.valueOf(defender)); j.addProperty("defender", true); }
            j.addProperty("value", def.get(t));
            if (t != null) j.addProperty("lethal", lethalFor(attacker, (CardView) t));
            arr.add(j);
        }
        o.add("targets", arr);
        o.addProperty("ordered", !overrideOrder);
        o.addProperty("trample", trample && defender != null);
        JsonElement ans = ask("distribute", "Danni di " + attacker.getCurrentState().getTranslatedName(), o);
        List<Integer> v = ints(ans);
        if (v.size() != targets.size()) return def;
        int sum = 0; for (int x : v) sum += x;
        if (sum != damage) return def;
        // rule 510.1c: a later target gets damage only if every earlier blocker got lethal damage (legacy ordering);
        // with modern rules only trample damage to the player needs lethal damage on every blocker
        for (int i = 0; i < targets.size(); i++) {
            if (targets.get(i) == null) continue;
            if (asUnblocked) continue;
            if (overrideOrder) {
                int lethal = lethalFor(attacker, (CardView) targets.get(i));
                int toPlayer = 0; for (int k = 0; k < targets.size(); k++) if (targets.get(k) == null) toPlayer += v.get(k);
                if (toPlayer > 0 && v.get(i) < lethal) return def;
                continue;
            }
            int lethal = lethalFor(attacker, (CardView) targets.get(i));
            int later = 0; for (int k = i + 1; k < targets.size(); k++) later += v.get(k);
            if (later > 0 && v.get(i) < lethal) return def;
        }
        Map<CardView, Integer> r = new LinkedHashMap<>();
        for (int i = 0; i < targets.size(); i++) r.put((CardView) targets.get(i), v.get(i));
        return r;
    }

    @Override public Map<Object, Integer> assignGenericAmount(CardView source, Map<Object, Integer> targets, int amount, boolean atLeastOne, String label) {
        List<Object> keys = new ArrayList<>(targets.keySet());
        Map<Object, Integer> def = new LinkedHashMap<>();
        int each = keys.isEmpty() ? 0 : amount / keys.size(), rest = keys.isEmpty() ? 0 : amount % keys.size();
        for (int i = 0; i < keys.size(); i++) def.put(keys.get(i), each + (i < rest ? 1 : 0));
        JsonObject o = new JsonObject();
        o.addProperty("amount", amount);
        o.addProperty("atLeastOne", atLeastOne);
        o.addProperty("unit", label == null ? "" : label);
        if (source != null) o.add("source", card(source, null, true));
        JsonArray arr = new JsonArray();
        for (Object k : keys) { JsonObject j = option(k, null); j.addProperty("value", def.get(k)); arr.add(j); }
        o.add("targets", arr);
        List<Integer> v = ints(ask("distribute", "Dividi " + amount, o));
        if (v.size() != keys.size()) return def;
        int sum = 0; for (int x : v) sum += x;
        if (sum != amount) return def;
        if (atLeastOne) for (int x : v) if (x < 1) return def;
        Map<Object, Integer> r = new LinkedHashMap<>();
        for (int i = 0; i < keys.size(); i++) r.put(keys.get(i), v.get(i));
        return r;
    }

    @Override public SpellAbilityView getAbilityToPlay(CardView hostCard, List<SpellAbilityView> abilities, ITriggerEvent ev) {
        if (abilities.isEmpty()) return null;
        List<SpellAbilityView> all = abilities;
        if (ev != null) {
            all = new ArrayList<>();
            for (SpellAbilityView v : abilities) if (v.canPlay()) all.add(v);
            if (all.isEmpty()) { flashIncorrectAction(); return null; }
        }
        if (all.size() == 1 && !all.get(0).promptIfOnlyPossibleAbility()) return all.get(0);
        final Map<SpellAbilityView, String> labels = abilityLabels(hostCard, abilities, all);
        List<SpellAbilityView> r = pick("choose", "Cosa vuoi fare con " + (hostCard == null ? "questa carta" : hostCard.getCurrentState().getTranslatedName()) + "?", 0, 1, all, v -> labels.getOrDefault(v, v.getDescription()), null);
        return r == null || r.isEmpty() ? null : r.get(0);
    }

    /** Labels for the ability menu: identical descriptions (e.g. Force of Will's alternative cost) get their cost added. */
    private static final Map<String, String> ALT_IT = new HashMap<>();
    static {
        String[][] m = {{"WebSlinging", "Lancio di ragnatela"}, {"Mayhem", "Caos"}, {"Sneak", "Furtività"}, {"Freerunning", "Corsa libera"}, {"Warp", "Distorsione"}, {"Impending", "Imminente"}, {"Prototype", "Prototipo"}, {"Evoke", "Evocare"}, {"Dash", "Accelerare"}, {"Flashback", "Flashback"}, {"Foretold", "Predire"}, {"Plotted", "Complottare"}, {"Overload", "Sovraccarico"},
            {"Madness", "Follia"}, {"Escape", "Fuga"}, {"Bestow", "Conferire"}, {"Blitz", "Blitz"}, {"Emerge", "Emergere"}, {"Prowl", "Aggirarsi"}, {"Spectacle", "Spettacolo"},
            {"Surge", "Impeto"}, {"Awaken", "Risvegliare"}, {"Disturb", "Disturbare"}, {"Mutate", "Mutare"}, {"Impending", "Imminente"}, {"Warp", "Distorsione"}, {"Harmonize", "Armonizzare"}};
        for (String[] x : m) ALT_IT.put(x[0], x[1]);
    }

    /** Labels for the ability menu: alternative and keyword costs (evoke, flashback, morph, Force of Will...) always show what they cost. */
    private Map<SpellAbilityView, String> abilityLabels(CardView host, List<SpellAbilityView> full, List<SpellAbilityView> shown) {
        Map<SpellAbilityView, String> out = new HashMap<>();
        Map<String, Integer> count = new HashMap<>();
        for (SpellAbilityView v : shown) count.merge(String.valueOf(v.getDescription()).trim(), 1, Integer::sum);
        if (curPc == null || host == null || shown.size() < 2) return out;
        try {
            forge.game.card.Card real = curPc.getCard(host);
            if (real == null) return out;
            List<forge.game.spellability.SpellAbility> sas = real.getAllPossibleAbilities(curPc.getPlayer(), false);
            Map<Integer, forge.game.spellability.SpellAbility> byId = new HashMap<>();
            for (forge.game.spellability.SpellAbility sa : sas) byId.put(sa.getId(), sa);
            Map<SpellAbilityView, forge.game.spellability.SpellAbility> match = new HashMap<>();
            int i = 0;
            for (SpellAbilityView v : full) {
                forge.game.spellability.SpellAbility sa = byId.get(v.getId());
                if (sa == null && sas.size() == full.size()) sa = sas.get(i);
                i++;
                if (sa != null) match.put(v, sa);
            }
            if (match.size() < full.size()) {
                // AlternateAdditionalCost (Lightning Axe): the menu holds per-cast copies with their own ids
                List<forge.game.spellability.SpellAbility> ext = new ArrayList<>();
                for (forge.game.spellability.SpellAbility sa : sas) ext.addAll(forge.game.GameActionUtil.getAdditionalCostSpell(sa));
                if (ext.size() == full.size()) { match.clear(); for (int k = 0; k < full.size(); k++) match.put(full.get(k), ext.get(k)); }
            }
            // the plain cast cost, to spot spells that are cast another way
            String plain = null; Object plainState = null;
            for (SpellAbilityView v : shown) {
                forge.game.spellability.SpellAbility sa = match.get(v);
                if (sa != null && sa.isSpell() && sa.getAlternativeCost() == null && !sa.isCastFaceDown() && !sa.isFlashback() && sa.getRestrictions() != null) {
                    String c = sa.getPayCosts() == null ? "" : sa.getPayCosts().toSimpleString();
                    if (real.getManaCost() != null && c.equals(real.getManaCost().getSimpleString())) { plain = c; plainState = sa.getCardState(); break; }
                }
            }
            boolean anySpecial = false;
            for (SpellAbilityView v : shown) {
                forge.game.spellability.SpellAbility sa = match.get(v);
                if (sa == null) continue;
                String cost = sa.getPayCosts() == null ? "" : sa.getPayCosts().toSimpleString();
                String label = null;
                forge.card.CardStateName sn = sa.getCardStateName();
                String stName = sa.getCardState() == null ? "" : forge.util.CardTranslation.getTranslatedName(sa.getCardState().getName());
                if (sa.isForetelling()) label = "Predire (esilia a faccia in giù, la lanci in un turno successivo)";
                else if (sa.isPlotting()) label = "Complottare (esilia, la lanci gratis in un turno successivo)";
                else if (sa.isSpell() && (sn == forge.card.CardStateName.LeftSplit || sn == forge.card.CardStateName.RightSplit)) label = "Lancia " + stName;
                else if (sa.isSpell() && real.isSplitCard() && sa.getAlternativeCost() == null) label = "Lancia entrambe le metà (Fusione)";
                else if (sa.isAdventure()) label = "Lancia come Avventura: " + stName;
                else if (sa.isOmen()) label = "Lancia come Presagio: " + stName;
                else if (sa.isCastFaceDown()) label = "Lancia a faccia in giù (creatura 2/2)";
                else if (sa.getAlternativeCost() != null) { String k = sa.getAlternativeCost().name(); label = "Lancia con " + ALT_IT.getOrDefault(k, k); }
                else if (sa.isFlashback()) label = "Lancia con Flashback";
                else if (sa.isSpell() && plain != null && !cost.equals(plain) && sa.getCardState() == plainState) label = "Lancia con il costo alternativo";
                if (label != null) { anySpecial = true; out.put(v, label + (cost.isEmpty() ? "" : " · Costo: " + cost)); }
                else if (sa.isSpell() && plain != null && cost.equals(plain) && sa.getCardState() == plainState) out.put(v, "Lancia normalmente" + (cost.isEmpty() ? "" : " · Costo: " + cost));
                else if (count.getOrDefault(String.valueOf(v.getDescription()).trim(), 0) > 1) out.put(v, v.getDescription().trim() + " · Costo: " + cost);
            }
            if (anySpecial) for (SpellAbilityView v : shown) {
                forge.game.spellability.SpellAbility sa = match.get(v);
                if (sa != null && sa.isSpell() && !out.containsKey(v) && sa.getCardState() == plainState) {
                    String cost = sa.getPayCosts() == null ? "" : sa.getPayCosts().toSimpleString();
                    out.put(v, "Lancia normalmente" + (cost.isEmpty() ? "" : " · Costo: " + cost));
                }
            }
        } catch (Throwable ignored) { }
        return out;
    }

    @Override public String showInputDialog(String message, String title, FSkinProp icon, String initial, List<String> options, boolean numeric) {
        JsonObject o = new JsonObject();
        o.addProperty("message", message == null ? "" : message);
        o.addProperty("initial", initial == null ? "" : initial);
        o.addProperty("numeric", numeric);
        if (options != null) { JsonArray a = new JsonArray(); for (String s : options) a.add(s); o.add("choices", a); }
        for (int tries = 0; ; tries++) {
            JsonElement e = ask("input", title, o);
            if (e == null || e.isJsonNull()) return null;
            String v = e.getAsString().trim();
            if (!numeric || options != null) return v;
            try { int n = Integer.parseInt(v); if (n >= 0 && n <= 1000000) return String.valueOf(n); } catch (NumberFormatException ignored) { }
            if (tries >= 4) return null;
            o.addProperty("message", "Scrivi un numero intero da 0 a 1000000.");
        }
    }

    @Override public boolean confirm(CardView c, String question, boolean defaultYes, List<String> options) {
        JsonObject o = new JsonObject();
        o.addProperty("message", question == null ? "" : question);
        if (c != null) o.add("card", card(c, null, true));
        JsonArray a = new JsonArray();
        List<String> opts = options == null || options.isEmpty() ? Arrays.asList("Sì", "No") : options;
        for (String s : opts) a.add(s);
        o.add("choices", a);
        o.addProperty("def", defaultYes ? 0 : 1);
        JsonElement e = ask("buttons", "", o);
        boolean yes = e != null && !e.isJsonNull() && e.getAsInt() == 0;
        if (question != null && (question.contains("suddividere a tua scelta") || question.contains("divided as you choose"))) divideYes = yes;
        return yes;
    }
    private volatile boolean divideYes = false;

    /** Damage that kills this card: loyalty for planeswalkers (trample over planeswalkers), toughness otherwise. */
    private static int lethalFor(CardView attacker, CardView t) {
        if (attacker.getCurrentState().hasDeathtouch() && !t.getCurrentState().isPlaneswalker()) return 1;
        if (t.getCurrentState().isPlaneswalker() && !t.getCurrentState().isCreature()) {
            try { return Math.max(0, Integer.parseInt(t.getCurrentState().getLoyalty())); } catch (Exception ex) { return 0; }
        }
        return Math.max(0, t.getLethalDamage());
    }

    @Override public boolean showConfirmDialog(String message, String title, String yes, String no, boolean defaultYes) {
        JsonObject o = new JsonObject();
        o.addProperty("message", message == null ? "" : message);
        JsonArray a = new JsonArray(); a.add(yes == null ? "Sì" : yes); a.add(no == null ? "No" : no);
        o.add("choices", a);
        o.addProperty("def", defaultYes ? 0 : 1);
        JsonElement e = ask("buttons", title, o);
        return e != null && !e.isJsonNull() && e.getAsInt() == 0;
    }

    @Override public int showOptionDialog(String message, String title, FSkinProp icon, List<String> options, int defaultOption) {
        JsonObject o = new JsonObject();
        o.addProperty("message", message == null ? "" : message);
        JsonArray a = new JsonArray(); for (String s : options) a.add(s);
        o.add("choices", a);
        o.addProperty("def", defaultOption);
        JsonElement e = ask("buttons", title, o);
        return e == null || e.isJsonNull() ? defaultOption : e.getAsInt();
    }

    @Override public boolean isUiSetToSkipPhase(PlayerView playerTurn, PhaseType phase) {
        boolean mine = me != null && playerTurn != null && (playerTurn.getId() == me.getId() || isLocalPlayer(playerTurn));
        return !(mine ? stopsMine : stopsOpp).contains(phase.name());
    }

    private void notice(String kind, String message, String title) {
        JsonObject o = new JsonObject();
        o.addProperty("t", kind);
        o.addProperty("message", message == null ? "" : message);
        o.addProperty("title", title == null ? "" : title);
        send(o);
    }

    @Override public void alertUser() { notice("alert", "", ""); }
    @Override public void flashIncorrectAction() { notice("flash", "", ""); }
    @Override public void message(String message, String title) { notice("message", message, title); }
    @Override public void showErrorDialog(String message, String title) { notice("message", message, title); }

    /** After the player left the game, a game thread that waits on an input ends here instead of looping on released inputs. */
    @Override public void awaitInput(final java.util.concurrent.CountDownLatch done) throws InterruptedException {
        if ((muted || conceding) && Thread.currentThread() != concedeThread) throw new Abandoned();
        while (!done.await(500, TimeUnit.MILLISECONDS)) {
            if ((muted || conceding) && Thread.currentThread() != concedeThread) throw new Abandoned();
        }
    }

    /** Concedes the running game, if any, so its thread ends before a new match starts. */
    public boolean isMuted() { return muted; }
    public boolean isConceding() { return conceding; }

    public void concedeIfRunning() {
        try {
            GameView g = getGameView();
            IGameController gc = getGameController();
            concedeThread = Thread.currentThread();
            muted = true;
            if (!over && g != null && !g.isGameOver() && gc != null) gc.concede();
        } catch (Throwable ignored) { }
        shutdownLater();
    }

    /** Answers every open question with "nothing", so a game thread waiting on the page can move on. */
    public void releasePending() {
        for (CompletableFuture<JsonElement> f : new ArrayList<>(pending.values())) f.complete(JsonNull.INSTANCE);
        pending.clear();
    }

    @Override public void finishGame() {
        over = true;
        GameRecorder.end(conceding ? "abbandonata" : "finita");
        shutdownLater();
        releasePending();
        pushState();
        GameView g = getGameView();
        JsonObject o = new JsonObject();
        o.addProperty("t", "gameover");
        if (g != null) {
            o.addProperty("winner", String.valueOf(g.getWinningPlayerName()));
            o.addProperty("turn", g.getTurn());
            o.addProperty("draw", g.getOutcome() != null && g.getOutcome().isDraw());
        }
        send(o);
    }

    @Override public void openView(TrackableCollection<PlayerView> myPlayers) {
        if (myPlayers != null && !myPlayers.isEmpty()) me = myPlayers.iterator().next();
        JsonObject o = new JsonObject();
        o.addProperty("t", "start");
        o.addProperty("me", me == null ? -1 : me.getId());
        send(o);
        markDirty();
    }

    @Override public void showPromptMessage(PlayerView player, String message, CardView card) {
        prompt = message == null ? "" : message;
        if (prompt.contains("%s")) prompt = prompt.replace("%s", me != null ? me.getName() : "Tu");
        promptCard = card == null ? -1 : card.getId();
        markDirty();
    }

    @Override public void updateButtons(PlayerView owner, String l1, String l2, boolean e1, boolean e2, boolean focus1) {
        undoAvail = false;
        buttons = new String[]{l1 == null ? "" : l1, l2 == null ? "" : l2, e1 ? "1" : "0", e2 ? "1" : "0"};
        markDirty();
    }

    @Override public void updateButtons(PlayerView owner, String l1, String l2, boolean e1, boolean e2, boolean focus1, boolean undoAvailable) {
        // Forge puts Undo on the cancel button when an undo is possible: keep "end turn" on it and send undo separately
        if (undoAvailable) {
            undoAvail = true;
            buttons = new String[]{l1 == null ? "" : l1, "Concludi il turno", e1 ? "1" : "0", "1"};
            markDirty();
        } else updateButtons(owner, l1, l2, e1, e2, focus1);
    }

    @Override protected void updateCurrentPlayer(PlayerView player) { markDirty(); }
    @Override public void setCard(CardView card) { }
    @Override public void setPanelSelection(CardView hostCard) { }
    @Override public void setPlayerAvatar(LobbyPlayer player, IHasIcon ihi) { }
    @Override public void showCombat() { markDirty(); }

    // all model changes just schedule a fresh snapshot
    @Override public void updatePhase(boolean saveState) { markDirty(); }
    @Override public void updateTurn(PlayerView player) { markDirty(); }
    @Override public void updatePlayerControl() { markDirty(); }
    @Override public void updateStack() { markDirty(); }
    @Override public void updateZones(Iterable<forge.player.PlayerZoneUpdate> z) { markDirty(); }
    @Override public void updateCards(Iterable<CardView> cards) { markDirty(); }
    @Override public void refreshCardDetails(Iterable<CardView> cards) { markDirty(); }
    @Override public void refreshField() { markDirty(); }
    @Override public void updateManaPool(Iterable<PlayerView> p) { markDirty(); }
    @Override public void updateLives(Iterable<PlayerView> p) { markDirty(); }
    @Override public void setSelection(final forge.gamemodes.match.Selection next) { super.setSelection(next); markDirty(); }

    public boolean isOver() { return over; }
    public PlayerView getMe() { return me; }

    /** some Italian oracles have their paragraphs glued ("RapiditàOgniqualvolta…"): split them when that gives the English line count */
    static String unglue(String tr, String en) {
        if (tr == null || tr.isEmpty() || en == null || en.isEmpty()) return tr;
        String[] t = tr.split("\\r?\\n\\r?\\n|\\\\n"), e = en.trim().split("(?:\\\\n|\\r?\\n)+");
        if (t.length >= e.length) return tr;
        java.util.List<String> parts = new java.util.ArrayList<>();
        for (String x : t) parts.addAll(java.util.Arrays.asList(x.split("(?<=[a-zà-ù]{3})(?=[A-ZÈÀ][a-zà-ù])|(?<=[a-zà-ù]{2}[.)])(?=[A-ZÈÀ{])|(?<=\\d\\.)(?=[A-ZÈÀ][a-zà-ù])|(?<=\\})(?=[A-ZÈÀ][a-zà-ù'][a-zà-ù])|(?<=\\.\\))(?=[A-ZÈÀ{])|(?<=\\.\")(?=[A-ZÈÀ][a-zà-ù])|(?<=[.)\"])(?=[-−+]\\d+:)|(?<=[.)\"])(?=[-−+]X:)|(?<=[.)\"])(?=0:)|(?<=[A-Za-zà-ù][.)])(?=[A-ZÈÀ{])|(?<=\\.\"|\"\\.)(?=[A-ZÈÀ{])|(?<=\\}\\.)(?=[A-Z])|(?<=\\d\\.)(?=\\{)|(?<=[a-zà-ù]{3})(?=[A-Z]')|(?<=[.—])(?=•)")));
        return parts.size() == e.length && t.length < parts.size() ? String.join("\\n", parts) : tr;
    }
}
