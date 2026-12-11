package it.simone.forgearena;

import com.google.gson.*;
import forge.StaticData;
import forge.card.CardDb;
import forge.card.CardEdition;
import forge.card.CardRules;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.util.CardTranslation;

import java.text.SimpleDateFormat;
import java.util.*;

/** What the engine knows about card names: whether they exist, and their printings (for the edition picker). */
public final class CardInfo {
    /** names: JSON array of card names. Returns {name: {...}} */
    public static String lookup(String namesJson) {
        JsonArray names = JsonParser.parseString(namesJson).getAsJsonArray();
        StaticData db = FModel.getMagicDb();
        CardDb cards = db.getCommonCards();
        SimpleDateFormat ymd = new SimpleDateFormat("yyyy-MM-dd");
        JsonObject out = new JsonObject();
        Map<String, CardRules> partnerish = new LinkedHashMap<>();
        for (JsonElement e : names) {
            String asked = e.getAsString();
            JsonObject j = new JsonObject();
            List<PaperCard> all = null;
            String look = asked.replace('\u2019', '\'').replace('\u2018', '\'').replace('\u201c', '"').replace('\u201d', '"').replace("\u00c6", "Ae").replace("\u00e6", "ae").trim();
            all = SimRunner.exactPrints(look);
            if (all.isEmpty() && look.contains(" // ")) all = SimRunner.exactPrints(look.split(" // ")[0]);
            if (all == null || all.isEmpty()) {
                j.addProperty("ok", false);
                out.add(asked, j);
                continue;
            }
            PaperCard first = all.get(0);
            CardRules r = first.getRules();
            j.addProperty("ok", true);
            j.addProperty("name", first.getName());
            j.addProperty("tname", CardTranslation.getTranslatedName(first.getName()));
            j.addProperty("type", r.getType().toString());
            j.addProperty("cost", r.getManaCost() == null ? "" : r.getManaCost().toString());
            j.addProperty("cmc", r.getManaCost() == null ? 0 : r.getManaCost().getCMC());
            j.addProperty("land", r.getType().isLand());
            j.addProperty("creature", r.getType().isCreature());
            j.addProperty("commander", r.canBeCommander());
            j.addProperty("partner", r.canBePartnerCommander());
            j.addProperty("background", r.canBeBackground());
            j.addProperty("companion", r.getMainPart().getKeywords() != null && String.valueOf(r.getMainPart().getKeywords()).contains("Companion"));
            if (r.canBePartnerCommander()) partnerish.put(asked, r);
            String ot = r.getOracleText() == null ? "" : r.getOracleText();
            j.addProperty("anyN", ot.contains("A deck can have any number") ? 99 : ot.contains("A deck can have up to seven") ? 7 : ot.contains("A deck can have up to nine") ? 9 : 1);
            j.addProperty("ci", r.getColorIdentity().toString());
            JsonArray prints = new JsonArray();
            List<PaperCard> sorted = new ArrayList<>(all);
            sorted.sort((a, b) -> {
                CardEdition ea = db.getEditions().get(a.getEdition()), eb = db.getEditions().get(b.getEdition());
                Date da = ea == null ? null : ea.getDate(), dbb = eb == null ? null : eb.getDate();
                if (da == null || dbb == null) return 0;
                return dbb.compareTo(da);
            });
            for (PaperCard pc : sorted) {
                CardEdition ed = db.getEditions().get(pc.getEdition());
                JsonObject p = new JsonObject();
                p.addProperty("set", pc.getEdition());
                p.addProperty("num", pc.getCollectorNumber());
                p.addProperty("art", pc.getArtIndex());
                if (ed != null) {
                    p.addProperty("setName", ed.getName());
                    if (ed.getDate() != null) p.addProperty("date", ymd.format(ed.getDate()));
                    p.addProperty("kind", String.valueOf(ed.getType()));
                }
                prints.add(p);
            }
            j.add("prints", prints);
            out.add(asked, j);
        }
        // legal commander pairs among the asked names (partner, partner with, backgrounds, friends forever...)
        for (Map.Entry<String, CardRules> a : partnerish.entrySet()) {
            JsonArray pairs = new JsonArray();
            for (Map.Entry<String, CardRules> b : partnerish.entrySet()) {
                if (a.getKey().equals(b.getKey())) continue;
                try { if (a.getValue().canBePartnerCommanders(b.getValue())) pairs.add(b.getValue().getName()); } catch (Exception ex) { }
            }
            out.getAsJsonObject(a.getKey()).add("pairs", pairs);
        }
        return out.toString();
    }
}
