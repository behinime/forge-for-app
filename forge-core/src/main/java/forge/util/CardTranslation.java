package forge.util;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.tuple.Pair;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class CardTranslation {

    private static Map <String, String> translatednames;
    private static Map <String, String> translatedtypes;
    private static Map <String, String> translatedoracles;
    private static Map <String, List <Pair <String, String> > > oracleMappings;
    private static Map <String, Map <String, String> > translatedCaches;
    private static Map <String, String> sharedCache;
    private static Map <String, String> translatedEffectNames;
    private static Map <String, String> translatedTokenNames;
    private static final List <String> knownEffectNames = Arrays.asList("The Ring", "The Monarch", "The Initiative", "City's Blessing", "Keyword Effects");
    private static final Pattern TRANSLATION_INVARIANT = Pattern.compile("\\{[^}]{1,6}\\}|[+-]\\d+/[+-]\\d+");
    private static String languageSelected = "en-US";

    private static void readTranslationFile(String language, String languagesDirectory) {
        String filename = "cardnames-" + language + ".txt";

        try (LineReader translationFile = new LineReader(Files.newInputStream(Paths.get(languagesDirectory + filename)), StandardCharsets.UTF_8)) {
            for (String line : translationFile.readLines()) {
                String[] matches = line.split("\\|");
                if (matches.length >= 2) {
                    if (matches[0].indexOf('$') > 0) {
                        //Functional variant, e.g. "Garbage Elemental $C"
                        String[] variantSplit = matches[0].split("\\s*\\$", 2);
                        if(variantSplit.length > 1) {
                            //Add the base name to the translated names.
                            translatednames.put(variantSplit[0], matches[1]);
                            matches[0] = variantSplit[0] + " $" + variantSplit[1]; //Standardize storage.
                        }
                    }
                    translatednames.put(matches[0], matches[1]);
                }
                if (matches.length >= 3) {
                    translatedtypes.put(matches[0], matches[2]);
                }
                if (matches.length >= 4) {
                    String toracle = matches[3];
                    // Workaround to remove additional //Level_2// and //Level_3// lines from non-English Class cards
                    toracle = toracle.replace("//Level_2//\\n", "").replace("//Level_3//\\n", "");
                    // Saga creatures (Summon: Bahamut) have a lone "//" line between chapters and abilities,
                    // absent from the English oracle: it would shift every line after it
                    toracle = toracle.replace("\\n//\\n", "\\n");
                    // Workaround for roll dice cards
                    toracle = toracle.replace("\\n", "\r\n\r\n").replace("VERT", "|");
                    translatedoracles.put(matches[0], toracle);
                }
            }
        } catch (IOException e) {
            if (!"en-US".equalsIgnoreCase(language))
                System.err.println("Error reading translation file: cardnames-" + language + ".txt");
        }
    }

    /** some half names translate to the whole pair ("Commit" -> "Commit // Memory"): keep only this half */
    private static String halfOf(String name, String tr, int side) {
        if (tr == null || !tr.contains(" // ") || name.contains(" // ")) return tr;
        String[] parts = tr.split(" // ");
        for (String p : parts) if (p.equals(name)) return p;
        if (side >= 0 && side < parts.length) return parts[side];
        // ask the card database which side this half is ("Bustle" is the right half of "Hustle // Bustle")
        try {
            forge.StaticData sd = forge.StaticData.instance();
            if (sd != null && parts.length == 2) {
                forge.card.CardRules r = sd.getCommonCards().getRules(name, true);
                if (r != null && r.getOtherPart() != null) {
                    if (name.equalsIgnoreCase(r.getMainPart().getName())) return parts[0];
                    if (name.equalsIgnoreCase(r.getOtherPart().getName())) return parts[1];
                }
            }
        } catch (Throwable ignored) { }
        // the other half's own translation tells which part is not this one
        for (int i = 0; i < parts.length; i++) {
            if (translatednames.containsValue(parts[i]) && parts.length == 2) return parts[1 - i];
        }
        return parts[0];
    }

    /** "Emblem — Chandra, Torch of Defiance": the quoted text of the emblem in the planeswalker's Italian oracle */
    public static String getEmblemText(String emblemName) {
        if (emblemName == null || !emblemName.startsWith("Emblem — ")) return null;
        String pw = emblemName.substring(9).replaceAll("\\([^()]*\\)", "").trim();
        String key = translatedoracles.containsKey(pw) ? pw : null;
        if (key == null) for (String k : translatedoracles.keySet()) if (k.equalsIgnoreCase(pw)) { key = k; break; }
        if (key == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("emblema con [\"“«](.+?)[\"”»](?:\\.|$|\\s)", java.util.regex.Pattern.DOTALL).matcher(translatedoracles.get(key));
        StringBuilder sb = new StringBuilder();
        while (m.find()) { if (sb.length() > 0) sb.append("\n"); sb.append(m.group(1).trim()); }
        if (sb.length() == 0) {
            // old wording without "emblema con": the last loyalty line ("-8: Per il resto della partita, …")
            String[] ls = translatedoracles.get(key).split("\r?\n+|(?<=[.\"])(?=[-−]\\d+:)");
            for (int i = ls.length - 1; i >= 0; i--) {
                String l = ls[i].trim();
                if (l.matches("^[-−]\\d+:.*")) {
                    l = l.replaceFirst("^[-−]\\d+:\\s*", "").replaceFirst("^Per il resto della partita, ", "");
                    if (!l.isEmpty()) return Character.toUpperCase(l.charAt(0)) + l.substring(1);
                }
            }
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    public static String getTranslatedName(String name) {
        if (needsTranslation()) {
            if (name.contains(" // ")) {
                int splitIndex = name.indexOf(" // ");
                String leftname = name.substring(0, splitIndex);
                String rightname = name.substring(splitIndex + 4);
                return halfOf(leftname, translatednames.getOrDefault(leftname, leftname), 0) + " // " + halfOf(rightname, translatednames.getOrDefault(rightname, rightname), 1);
            }
            String whole = translatednames.get(name);
            if (whole != null && whole.contains(" // ")) return halfOf(name, whole, -1);
            try {
                if (name.endsWith(" Token")) {
                    return translateTokenName(name);
                } else if (name.startsWith("Emblem — ") || name.contains("'s Effect") || name.contains("'s Boon")) {
                    return translateEffectNames(name);
                } else if (knownEffectNames.contains(name)) {
                    return translateKnownEffectNames(name);
                } else {
                    String tname = translatednames.get(name);
                    return (tname == null || tname.isEmpty()) ? name : tname;
                }
            } catch (Exception e) {
                return name;
            }
        }
        return name;
    }

    public static String getTranslatedName(ITranslatable card) {
        return getTranslatedName(card.getUntranslatedName());
    }

    private static String translateTokenName(String name) {
        if (translatedTokenNames == null)
            translatedTokenNames = new HashMap<>();
        String ttype = translatedTokenNames.get(name);
        if (ttype == null) {
            String sub = name.replace(" Token", "");
            ttype = Localizer.getInstance().getMessageorUseDefault("lbl" + sub, "");
            if (ttype == null || ttype.isEmpty()) {
                ttype = name;
            } else {
                ttype = ttype  + " " + Localizer.getInstance().getMessage("lblToken");
            }
            translatedTokenNames.put(name, ttype);
            return ttype;
        } else {
            return ttype;
        }
    }

    private static String translateKnownEffectNames(String name) {
        if (translatedEffectNames == null)
            translatedEffectNames = new HashMap<>();
        String fname = translatedEffectNames.get(name);
        if (fname == null) {
            switch (name) {
                case "The Ring":
                    fname = Localizer.getInstance().getMessage("lblTheRing");
                    translatedEffectNames.put(name, fname);
                    return fname;
                case "The Monarch":
                    fname = Localizer.getInstance().getMessage("lblTheMonarch");
                    translatedEffectNames.put(name, fname);
                    return fname;
                case "The Initiative":
                    fname = Localizer.getInstance().getMessage("lblTheInitiative");
                    translatedEffectNames.put(name, fname);
                    return fname;
                case "City's Blessing":
                    fname = Localizer.getInstance().getMessage("lblCityBlessing");
                    translatedEffectNames.put(name, fname);
                    return fname;
                case "Keyword Effects":
                    fname = Localizer.getInstance().getMessage("lblKeywordEffects");
                    translatedEffectNames.put(name, fname);
                    return fname;
                default:
                    return name;
            }
        } else {
            return fname;
        }
    }

    private static String translateEffectNames(String name) {
        if (translatedEffectNames == null)
            translatedEffectNames = new HashMap<>();
        String fname = translatedEffectNames.get(name);
        if (fname == null) {
            String finalname = name.replaceAll("\\([^()]*\\)", "");
            if (finalname.contains(" 's Effect")) {
                finalname = finalname.replace( " 's Effect", "");
                fname = translatednames.get(finalname);
                if (fname == null || fname.isEmpty())
                    fname = finalname;
                else {
                    fname = fname + " " + Localizer.getInstance().getMessage("lblEffect");
                }
                translatedEffectNames.put(name, fname);
                return fname;
            } else if (finalname.contains("'s Effect")) {
                finalname = finalname.replace( "'s Effect", "");
                fname = translatednames.get(finalname);
                if (fname == null || fname.isEmpty())
                    fname = finalname;
                else {
                    fname = fname + " " + Localizer.getInstance().getMessage("lblEffect");
                }
                translatedEffectNames.put(name, fname);
                return fname;
            } else if (finalname.contains(" 's Boon")) {
                finalname = finalname.replace( " 's Boon", "");
                fname = translatednames.get(finalname);
                if (fname == null || fname.isEmpty())
                    fname = finalname;
                else {
                    fname = fname + " " + Localizer.getInstance().getMessage("lblBoon");
                }
                translatedEffectNames.put(name, fname);
                return fname;
            } else if (finalname.contains("'s Boon")) {
                finalname = finalname.replace( "'s Boon", "");
                fname = translatednames.get(finalname);
                if (fname == null || fname.isEmpty())
                    fname = finalname;
                else {
                    fname = fname + " " + Localizer.getInstance().getMessage("lblBoon");
                }
                translatedEffectNames.put(name, fname);
                return fname;
            } else if (finalname.startsWith("Emblem — ")) {
                String []s = finalname.split(" — ");
                try {
                    String pw = s[1].endsWith(" ") ? s[1].substring(0, s[1].lastIndexOf(" ")) : s[1];
                    fname = translatednames.get(pw);
                    if (fname == null || fname.isEmpty()) {
                        // Forge capitalises every word ("Liliana Of The Dark Realms"): match ignoring case
                        for (Map.Entry<String, String> e : translatednames.entrySet())
                            if (e.getKey().equalsIgnoreCase(pw)) { fname = e.getValue(); break; }
                    }
                    if (fname == null || fname.isEmpty())
                        fname = finalname;
                    else {
                        fname = fname + " " + Localizer.getInstance().getMessage("lblEmblem");
                    }
                    translatedEffectNames.put(name, fname);
                    return fname;
                } catch (Exception e) {
                    //e.printStackTrace();
                }
            }
            return name;
        } else {
            return fname;
        }
    }

    public static String getTranslatedType(String name, String originaltype) {
        if (needsTranslation()) {
            String ttype = translatedtypes.get(name);
            return ttype == null ? originaltype : ttype;
        }

        return originaltype;
    }

    public static String getTranslatedType(ITranslatable item) {
        if (!needsTranslation())
            return item.getUntranslatedType();
        return translatedtypes.getOrDefault(item.getTranslationKey(), item.getUntranslatedType());
    }

    public static String getTranslatedOracle(String name) {
        if (needsTranslation()) {
            String toracle = translatedoracles.get(name);
            return toracle == null ? "" : toracle;
        }

        return "";
    }

    public static String getTranslatedOracle(ITranslatable card) {
        if(!needsTranslation())
            return ""; //card.getUntranslatedOracle();
        //Fallbacks and english versions of oracle texts are handled elsewhere.
        return translatedoracles.getOrDefault(card.getTranslationKey(), "");
    }

    public static HashMap<String, String> getTranslationTexts(ITranslatable card) {
        return getTranslationTexts(card, null);
    }

    public static HashMap<String, String> getTranslationTexts(ITranslatable cardMain, ITranslatable cardOther) {
        if(!needsTranslation()) return null;
        HashMap<String, String> translations = new HashMap<>();
        translations.put("name", getTranslatedName(cardMain));
        translations.put("oracle", getTranslatedOracle(cardMain));
        if(cardOther == null) {
            translations.put("altname", "");
            translations.put("altoracle", "");
        }
        else {
            translations.put("altname", getTranslatedName(cardOther));
            translations.put("altoracle", getTranslatedOracle(cardOther));
        }
        return translations;
    }

    public static String getLanguageSelected() {
        return languageSelected;
    }

    private static boolean needsTranslation() {
        return !languageSelected.equals("en-US");
    }

    public static void preloadTranslation(String language, String languagesDirectory) {
        languageSelected = language;

        if (needsTranslation()) {
            translatednames = new HashMap<>();
            translatedtypes = new HashMap<>();
            translatedoracles = new HashMap<>();
            oracleMappings = new HashMap<>();
            // read from the game thread and the EDT both, and computeIfAbsent on a plain
            // HashMap is not safe under that
            translatedCaches = new ConcurrentHashMap<>();
            sharedCache = new ConcurrentHashMap<>();
            readTranslationFile(languageSelected, languagesDirectory);
        }
    }

    private static String replaceCardName(String language, String name, String toracle) {
        String nickName = language.equals("en-US") ? Lang.getEnglishInstance().getNickName(name) : Lang.getInstance().getNickName(name);
        String result = TextUtil.fastReplace(toracle, name, "CARDNAME");
        if (!nickName.equals(name)) {
            result = TextUtil.fastReplace(result, nickName, "NICKNAME");
        }
        return result;
    }

    public static void buildOracleMapping(String faceName, String oracleText, String variantName) {
        String translationKey = faceName;
        if(variantName != null)
            translationKey = faceName + " $" + variantName;
        if (!needsTranslation() || oracleMappings.containsKey(translationKey)) return;
        String translatedText = getTranslatedOracle(translationKey);
        if (translatedText.isEmpty()) {
            // english card only, fall back
            return;
        }
        String translatedName = getTranslatedName(translationKey);
        List <Pair <String, String> > mapping = new ArrayList<>();
        String [] splitOracleText = oracleText.split("\\\\n");
        String [] splitTranslatedText = translatedText.split("\r\n\r\n");

        // Italian prints a hybrid-mana reminder line the English oracle leaves out: drop it
        if (splitTranslatedText.length == splitOracleText.length + 1 && splitTranslatedText[0].trim().startsWith("(")
                && !splitOracleText[0].trim().startsWith("(")) {
            splitTranslatedText = Arrays.copyOfRange(splitTranslatedText, 1, splitTranslatedText.length);
        }
        // Old modal cards: English "Choose one —" + "• mode" lines, Italian folds them into one
        // paragraph joined by "; oppure". Pair the bullets with that paragraph's pieces.
        if (splitTranslatedText.length < splitOracleText.length) {
            List<Pair<String, String>> modal = modalMapping(faceName, translatedName, splitOracleText, splitTranslatedText);
            if (modal != null) {
                oracleMappings.put(translationKey, modal);
                return;
            }
        }

        // some Italian oracles have their paragraphs glued together ("RapiditàOgniqualvolta…"): split them back
        if (splitTranslatedText.length < splitOracleText.length) {
            List<String> parts = new ArrayList<>();
            for (String t : splitTranslatedText) {
                parts.addAll(Arrays.asList(t.split("(?<=[a-zà-ù]{3})(?=[A-ZÈÀ][a-zà-ù])|(?<=[a-zà-ù]{2}[.)])(?=[A-ZÈÀ{])|(?<=\\d\\.)(?=[A-ZÈÀ][a-zà-ù])|(?<=\\})(?=[A-ZÈÀ][a-zà-ù'][a-zà-ù])|(?<=\\.\\))(?=[A-ZÈÀ{])|(?<=\\.\")(?=[A-ZÈÀ][a-zà-ù])|(?<=[.)\"])(?=[-−+]\\d+:)|(?<=[.)\"])(?=[-−+]X:)|(?<=[.)\"])(?=0:)|(?<=[A-Za-zà-ù][.)])(?=[A-ZÈÀ{])|(?<=\\.\"|\"\\.)(?=[A-ZÈÀ{])|(?<=\\}\\.)(?=[A-Z])|(?<=\\d\\.)(?=\\{)|(?<=[a-zà-ù]{3})(?=[A-Z]')|(?<=[.—])(?=•)")));
            }
            if (parts.size() == splitOracleText.length) {
                splitTranslatedText = parts.toArray(new String[0]);
            }
        }

        int offset = leadingLineOffset(splitOracleText, splitTranslatedText);

        for (int i = 0; i < splitOracleText.length; i++) {
            String toracle = replaceCardName("en-US", faceName, splitOracleText[i]);
            // Remove reminder text in English oracle text unless entire line is reminder text
            if (!toracle.startsWith("(")) {
                toracle = toracle.replaceAll("\\(.*\\)", "");
            }
            // A translated oracle can have fewer lines than the English one. Give the uncovered
            // lines an entry of their own anyway, with no translation - otherwise they match some
            // other line's entry and two abilities display the same text.
            int t = i - offset;
            String ttranslated = t >= 0 && t < splitTranslatedText.length
                    ? replaceCardName(languageSelected, translatedName, sameChapters(splitOracleText[i], splitTranslatedText[t]))
                    : null;
            mapping.add(Pair.of(toracle, ttranslated));
        }
        oracleMappings.put(translationKey, mapping);
    }

    private static List<Pair<String, String>> modalMapping(String faceName, String translatedName, String[] oracle, String[] translated) {
        // group English lines: a "Choose ... —" header and its "• " lines count as one
        List<List<Integer>> groups = new ArrayList<>();
        for (int i = 0; i < oracle.length; i++) {
            if (oracle[i].startsWith("•") && !groups.isEmpty()) {
                List<Integer> g = groups.get(groups.size() - 1);
                if (oracle[g.get(0)].trim().endsWith("—") || oracle[g.get(g.size() - 1)].startsWith("•")) {
                    g.add(i);
                    continue;
                }
            }
            List<Integer> g = new ArrayList<>();
            g.add(i);
            groups.add(g);
        }
        if (groups.size() != translated.length || groups.size() == oracle.length) return null;
        List<Pair<String, String>> mapping = new ArrayList<>();
        for (int gi = 0; gi < groups.size(); gi++) {
            List<Integer> g = groups.get(gi);
            String tr = replaceCardName(languageSelected, translatedName, translated[gi]);
            String[] pieces = null;
            String head = tr;
            if (g.size() > 1) {
                String body = tr;
                Matcher hm = MODAL_HEAD.matcher(tr);
                if (hm.find()) {
                    head = tr.substring(0, hm.end()).trim();
                    body = tr.substring(hm.end()).trim();
                }
                String[] ps = body.split(";\\s*oppure\\s+");
                if (ps.length == g.size() - 1) pieces = ps;
                if (pieces == null) {
                    // newer Italian oracles glue the bullets: "Scegli uno —• A.• B."
                    String[] bs = java.util.Arrays.stream(body.split("•")).map(String::trim).filter(x -> !x.isEmpty()).toArray(String[]::new);
                    if (bs.length == g.size() - 1) pieces = bs;
                    else if (bs.length == g.size() && head.equals(tr)) { head = bs[0]; pieces = java.util.Arrays.copyOfRange(bs, 1, bs.length); }
                }
            }
            for (int k = 0; k < g.size(); k++) {
                String toracle = replaceCardName("en-US", faceName, oracle[g.get(k)]);
                if (!toracle.startsWith("(")) toracle = toracle.replaceAll("\\(.*\\)", "");
                String t = tr;
                if (pieces != null) {
                    if (k == 0) {
                        t = head;
                    } else {
                        String pc = pieces[k - 1].trim();
                        if (!pc.endsWith(".")) pc = pc + ".";
                        t = Character.toUpperCase(pc.charAt(0)) + pc.substring(1);
                    }
                }
                mapping.add(Pair.of(toracle, t));
            }
        }
        return mapping;
    }

    private static final Pattern MODAL_HEAD = Pattern.compile("^(Scegli (una|uno|una o entrambe|uno o entrambi|una o più|due)[^—:]*?(—|:|seguenti))\\s*");

    private static final Pattern CHAPTERS = Pattern.compile("^([IVX]+(?:, [IVX]+)*)(?=\\s*\u2014)");

    /** A few translations misprint a Saga's chapter numbers ("I, II, II"): the English ones are right. */
    private static String sameChapters(String oracle, String translated) {
        Matcher en = CHAPTERS.matcher(oracle), other = CHAPTERS.matcher(translated);
        return en.find() && other.find() ? en.group(1) + translated.substring(other.end()) : translated;
    }

    /**
     * Translated oracles routinely reach us a line short, having folded a leading keyword line
     * - "Enchant creature", "Flying", "Devoid (...)" - into the line below it, which leaves
     * every remaining line paired with its neighbour's translation. Mana symbols and stat
     * changes survive translation unaltered, so where a line carries one they say which pairing
     * is right; where none does, the leading line is the one usually folded away.
     *
     * @return how far the translated lines have slipped against the English ones, 0 or 1
     */
    private static int leadingLineOffset(String [] oracle, String [] translated) {
        // the English opens with a reminder line the translation leaves out (some Sagas)
        if (oracle.length - translated.length == 1 && oracle[0].trim().startsWith("(") && oracle[0].trim().endsWith(")")
                && !translated[0].trim().startsWith("(")) {
            return 1;
        }
        if (oracle.length - translated.length != 1
                || !(oracle[0].startsWith("Enchant ") || isKeywordLine(oracle[0]))) {
            return 0;
        }
        int asIs = 0, shifted = 0;
        for (int t = 0; t < translated.length; t++) {
            List <String> theirs = translationInvariants(translated[t]);
            // a translated line carrying no marks of its own says nothing either way: plenty
            // of translations write a cost out in words where the English uses a symbol
            if (theirs.isEmpty()) {
                continue;
            }
            asIs += agreement(oracle[t], theirs);
            shifted += agreement(oracle[t + 1], theirs);
        }
        return asIs > shifted ? 0 : 1;
    }

    /** 1 where the English line's marks are the translated line's, -1 where they differ. */
    private static int agreement(String oracleLine, List <String> theirs) {
        List <String> marks = translationInvariants(oracleLine);
        return marks.isEmpty() ? 0 : marks.equals(theirs) ? 1 : -1;
    }

    /**
     * Whether a line is a keyword line - "Flying", "Devoid (...)", "Enchant creature",
     * "Renown 1 (...)" - rather than a sentence. This is the line translations fold into the
     * one below it. They fold sentences too, but keep those at the front, so for a sentence
     * the lines still pair from the top and there is nothing to realign.
     */
    private static boolean isKeywordLine(String line) {
        String bare = line.replaceAll("\\([^()]*\\)", "").trim();
        return bare.isEmpty() || (!bare.endsWith(".") && bare.split("\\s+").length <= 5);
    }

    /** The parts of an oracle line that read the same in every language. */
    private static List <String> translationInvariants(String line) {
        List <String> found = new ArrayList<>();
        Matcher m = TRANSLATION_INVARIANT.matcher(line);
        while (m.find()) {
            found.add(m.group());
        }
        return found;
    }

    public static String translateMultipleDescriptionText(String descText, ITranslatable card) {
        if (!needsTranslation()) return descText;
        String [] splitDescText = descText.split("\n");
        String result = descText;
        for (String text : splitDescText) {
            text = text.trim();
            if (text.isEmpty()) continue;
            String translated = translateSingleDescriptionText(text, card);
            if (!text.equals(translated)) {
                result = TextUtil.fastReplace(result, text, translated);
            } else {
                // keywords maybe combined into one line, split them and try translate again
                String [] splitKeywords = text.split(", ");
                if (splitKeywords.length <= 1) continue;
                for (String keyword : splitKeywords) {
                    if (keyword.contains(" ")) continue;
                    translated = translateSingleDescriptionText(keyword, card);
                    if (!keyword.equals(translated)) {
                        result = TextUtil.fastReplace(result, keyword, translated);
                    }
                }
            }
        }
        return result;
    }

    public static String translateSingleDescriptionText(String descText, ITranslatable card) {
        if (descText == null)
            return "";
        if (!needsTranslation()) return descText;
        // the answer comes out of one card's oracle mapping, so it can only be reused for that
        // card - two cards sharing an ability need not word its translation the same way
        String key = card.getTranslationKey();
        Map <String, String> cardCache = translatedCaches.computeIfAbsent(key, k -> new ConcurrentHashMap<>());
        if (cardCache.containsKey(descText)) return cardCache.get(descText);

        List <Pair <String, String> > mapping = oracleMappings.get(key);
        if (mapping == null) {
            // no mapping of its own - a clone that took a different name, say - so fall back to
            // whatever another card already worked out for this exact text
            String shared = sharedCache.get(descText);
            // another card's whole one-paragraph text (old modal cards) is not a translation of this line
            if (shared == null || shared.length() > descText.length() * 2 + 20 || shared.contains("; oppure")) return descText;
            return shared;
        }
        String result = descText;
        if (!mapping.isEmpty()) {
            result = translateSingleIngameText(descText, mapping);
        }
        cardCache.put(descText, result);
        if (!result.equals(descText)) {
            sharedCache.putIfAbsent(descText, result);
        }
        return result;
    }

    private static String translateSingleIngameText(String descText, List <Pair <String, String> > mapping) {
        String tcompare = descText.startsWith("(") ? descText : descText.replaceAll("\\(.*\\)", "");

        // Use Levenshtein Distance to find matching oracle text and replace it with translated text
        int candidateIndex = mapping.size();
        int minDistance = tcompare.length();
        // an oracle line that contains the whole text (or is contained in it) wins over a merely similar line
        String tc = tcompare.trim();
        // a description made of two or more whole oracle lines ("deals 3 damage… / Morbid — … instead"):
        // join their translations rather than keep only one of them
        {
            String tn = tc.replaceAll("\\s+", " ");
            StringBuilder joined = new StringBuilder();
            int hits = 0;
            boolean ok = true;
            for (int i = 0; i < mapping.size(); i++) {
                String toracle = mapping.get(i).getLeft();
                if (toracle == null) continue;
                String on = toracle.trim().replaceAll("\\s+", " ");
                if (on.length() >= 10 && on.length() < tn.length() && tn.contains(on)) {
                    if (mapping.get(i).getRight() == null) { ok = false; break; }
                    if (joined.length() > 0) joined.append(" ");
                    joined.append(mapping.get(i).getRight().trim());
                    hits++;
                }
            }
            if (ok && hits >= 2) return joined.toString();
        }
        for (int i = 0; i < mapping.size() && tc.length() > 12; i++) {
            String toracle = mapping.get(i).getLeft();
            if (toracle != null && (toracle.contains(tc) || (toracle.length() > 12 && toracle.length() * 5 >= tc.length() * 4 && tc.contains(toracle)))) {
                String translated = mapping.get(i).getRight();
                return translated == null ? descText : translated;
            }
        }
        // a description that holds one whole oracle line plus text of its own (targets filled in, a
        // sub-ability's text): translate that line in place and keep the rest - unless the whole text is
        // itself close to one oracle line (that line's translation is then the better answer)
        {
            boolean closeLine = false;
            for (int i = 0; i < mapping.size() && !closeLine; i++) {
                String toracle = mapping.get(i).getLeft();
                if (toracle == null) continue;
                int th = Math.max(4, Math.min(toracle.length(), tcompare.length()) / 6);
                if (StringUtils.getLevenshteinDistance(toracle.trim(), tc, th) != -1) closeLine = true;
            }
            String part = descText;
            boolean changed = false;
            for (int i = 0; i < mapping.size() && !closeLine; i++) {
                String toracle = mapping.get(i).getLeft();
                String tr = mapping.get(i).getRight();
                if (toracle == null || tr == null) continue;
                String on = toracle.trim().replaceAll("\\.$", "");
                int at = part.indexOf(on);
                if (on.length() > 24 && on.length() * 5 < tc.length() * 4 && at >= 0) {
                    // a line quoted inside another ability ("have \"{T}: Add…\"") is not that line
                    if (at > 0 && part.charAt(at - 1) == '"') continue;
                    String it = tr.trim().replaceAll("\\s*\\([^()]*\\)", "").replaceAll("\\.$", "");
                    String after = part.substring(at + on.length()).replaceFirst("^\\.?\\s*\\([^()]*\\)\\.?", ".");
                    part = part.substring(0, at) + it + after;
                    changed = true;
                }
            }
            if (changed) return part;
        }
        final boolean tTarget = tc.toLowerCase().contains("target"), tEach = tc.toLowerCase().matches("(?s).*\\b(each|all)\\b.*");
        for (int i = 0; i < mapping.size(); i++) {
            String toracle = mapping.get(i).getLeft();
            String lo = toracle == null ? "" : toracle.toLowerCase();
            // "return target X" and "return each X" are different abilities, however close the words
            if (tTarget != lo.contains("target") && tEach != lo.matches("(?s).*\\b(each|all)\\b.*")) continue;
            int threshold = Math.min(toracle.length(), tcompare.length()) / 3;
            int distance = StringUtils.getLevenshteinDistance(toracle, tcompare, threshold);
            if (distance != -1 && distance < minDistance) {
                minDistance = distance;
                candidateIndex = i;
            }
        }

        if (candidateIndex < mapping.size()) {
            String translated = mapping.get(candidateIndex).getRight();
            // an oracle line the translation does not cover carries no text of its own
            return translated == null ? descText : translated;
        }

        return descText;
    }

}
