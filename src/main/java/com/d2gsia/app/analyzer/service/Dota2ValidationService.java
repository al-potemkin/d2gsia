package com.d2gsia.app.analyzer.service;

import com.d2gsia.app.analyzer.model.Player;
import com.d2gsia.app.analyzer.model.Team;
import jakarta.annotation.PostConstruct;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.apache.logging.log4j.util.Strings;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * AI-generated data validation and normalization service.
 * <p>
 * Solves two fail-safe processing issues:
 * <ul>
 *  <li><b>Characters</b> — the AI may return an incomplete, modified, or non-existent name.
 *      Fuzzy match finds the closest official name from {@code dota2-heroes.txt}
 *      if the similarity is above the threshold. Otherwise, it retains the original AI-generated string.</li>
 *  <li><b>Nicknames</b> — normalizes spaces and case (trim + collapse whitespace).
 *      Contents are unchanged — nicknames are arbitrary in nature.</li>
 * </ul>
 */
@Slf4j
@Service
public class Dota2ValidationService {

    private static final String UNKNOWN = "unknown";
    private static final String SQUARE_BRACKET = "[";

    /**
     * Minimum similarity threshold (0.0–1.0) for a fuzzy match character.
     */
    @Value("${dota2.hero-match-threshold:0.6}")
    private double heroMatchThreshold;

    @Value("${dota2.heroes-file:dota2_character_list.txt}")
    private String heroesFile;

    private List<String> officialHeroes;

    @PostConstruct
    void loadHeroes() {
        officialHeroes = new ArrayList<>();
        ClassPathResource resource = new ClassPathResource(heroesFile);
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String hero = line.strip();
                if (!hero.isEmpty()) {
                    officialHeroes.add(hero);
                }
            }
        } catch (IOException e) {
            throw new RuntimeException("Can't load character list file.");
        }
        log.info("{} of {} official Dota 2 characters have been uploaded.", officialHeroes.size(), heroesFile);
    }

    /**
     * Validates and normalizes the list of commands.
     * Modifies the {@code character} and {@code nickname} fields for each player.
     *
     * @param teams - list of commands from the AI
     */
    public void validate(List<Team> teams) {
        teams.forEach(team -> {
            team.getPlayers().forEach(this::validatePlayer);
            team.setTeamSide(resolveTeamSide(team.getTeamSide()));
        });
    }

    // ── Player Validation ──────────────────────────────────────────────────────

    private void validatePlayer(Player player) {
        String normalizedNickname = normalizeNickname(player.getNickname());
        player.setNickname(normalizedNickname.isBlank() ? UNKNOWN : normalizedNickname);

        if (isUnknownCharacter(player.getCharacter())) {
            // AI returned null / empty string / "unknown" — set to Unknown if there is a nickname
            log.warn("Character is not defined for player '{}' - set '{}'",
                    player.getNickname(), UNKNOWN);
            player.setCharacter(UNKNOWN);
            return;
        }

        player.setCharacter(resolveHero(player.getCharacter()));
    }

    /**
     * Returns {@code true} if the character value is considered "unknown":
     * {@code null}, an empty/blank string, or the string "unknown" (case-insensitive).
     */
    private boolean isUnknownCharacter(String character) {
        return character == null
                || character.isBlank()
                || character.strip().equalsIgnoreCase(UNKNOWN);
    }

    // ── Nicknames ──────────────────────────────────────────────────────────────

    /**
     * Normalizes the nickname: removes leading/trailing spaces,
     * collapses multiple spaces inside into one.
     * The content remains unchanged—nicknames are arbitrary.
     */
    private String normalizeNickname(String nickname) {
        if (nickname == null) {
            return Strings.EMPTY;
        }
        if (nickname.contains(SQUARE_BRACKET)) {
            nickname = nickname.replaceAll("\\s*\\[[^\\[]*$", Strings.EMPTY);
        }
        return nickname.strip().replaceAll("\\s{2,}", " ");
    }

    // ── Team side: fuzzy match ────────────────────────────────────────────────

    private String resolveTeamSide(String raw) {
        // 1. Exact match
        for (TeamSide side : TeamSide.values()) {
            for (String alias : side.getAliases()) {
                if (alias.equalsIgnoreCase(raw.strip())) {
                    return side.getSideName();
                }
            }
        }

        // 2. Fuzzy match — looking for maximum similarity
        String bestMatch = null;
        double bestScore = 0.0;

        for (String alias : Arrays.stream(TeamSide.values()).flatMap(teamSide -> teamSide.getAliases().stream()).toList()) {
            double score = jaroWinkler(raw.strip().toLowerCase(), alias.toLowerCase());
            if (score > bestScore) {
                bestScore = score;
                bestMatch = alias;
            }
        }

        if (bestScore >= heroMatchThreshold) {
            log.info("Fuzzy match of team name: '{}' → '{}' (similarity: {})", raw, bestMatch, bestScore);
            return TeamSide.getSideNameByAlias(bestMatch);
        }

        // 3. Not recognized - leave original string
        log.warn("Team not recognized: '{}' (best similarity: {} < threshold: {}) — leave as is",
                raw, bestScore, heroMatchThreshold);
        return raw;
    }

    // ── Characters: fuzzy match ────────────────────────────────────────────────

    /**
     * Searches for a character's official name using fuzzy matching.
     * <ol>
     *  <li>Exact match (case-insensitive) - returns the official name.</li>
     *  <li>Fuzzy match using the Jaro-Winkler algorithm - if the similarity is above the threshold,
     *      returns the closest official name.</li>
     *  <li>No match found - returns the original AI string unchanged.</li>
     * </ol>
     *
     * @param raw AI character string
     * @return official name or original string if no match found
     */
    private String resolveHero(String raw) {
        // 1. Exact match
        for (String hero : officialHeroes) {
            if (hero.equalsIgnoreCase(raw.strip())) {
                return hero;
            }
        }

        // 2. Fuzzy match — looking for maximum similarity
        String bestMatch = null;
        double bestScore = 0.0;

        for (String hero : officialHeroes) {
            double score = jaroWinkler(raw.strip().toLowerCase(), hero.toLowerCase());
            if (score > bestScore) {
                bestScore = score;
                bestMatch = hero;
            }
        }

        if (bestScore >= heroMatchThreshold) {
            log.info("Fuzzy match of character name: '{}' → '{}' (similarity: {})", raw, bestMatch, bestScore);
            return bestMatch;
        }

        // 3. Not recognized - leave original string
        log.warn("Character not recognized: '{}' (best similarity: {} < threshold: {}) — leave as is",
                raw, bestScore, heroMatchThreshold);
        return raw;
    }

    // ── Algorithm Jaro-Winkler ─────────────────────────────────────────────────

    /**
     * Calculates the similarity of two strings using the Jaro-Winkler algorithm (0.0–1.0).
     * Works well for short strings (character names): it takes into account
     * common characters, their order, and the matching prefix bonus.
     */
    private double jaroWinkler(String s1, String s2) {
        double jaro = jaro(s1, s2);
        // Length of matching prefix (max 4 characters)
        int prefixLen = 0;
        int maxPrefix = Math.min(4, Math.min(s1.length(), s2.length()));
        while (prefixLen < maxPrefix && s1.charAt(prefixLen) == s2.charAt(prefixLen)) {
            prefixLen++;
        }
        return jaro + prefixLen * 0.1 * (1.0 - jaro);
    }

    private double jaro(String s1, String s2) {
        if (s1.isEmpty() && s2.isEmpty()) return 1.0;
        if (s1.isEmpty() || s2.isEmpty()) return 0.0;
        if (s1.equals(s2)) return 1.0;

        int matchWindow = Math.max(s1.length(), s2.length()) / 2 - 1;
        if (matchWindow < 0) matchWindow = 0;

        boolean[] s1Matched = new boolean[s1.length()];
        boolean[] s2Matched = new boolean[s2.length()];
        int matches = 0;

        for (int i = 0; i < s1.length(); i++) {
            int start = Math.max(0, i - matchWindow);
            int end = Math.min(i + matchWindow + 1, s2.length());
            for (int j = start; j < end; j++) {
                if (!s2Matched[j] && s1.charAt(i) == s2.charAt(j)) {
                    s1Matched[i] = true;
                    s2Matched[j] = true;
                    matches++;
                    break;
                }
            }
        }

        if (matches == 0) return 0.0;

        // Counting transpositions
        int transpositions = 0;
        int k = 0;
        for (int i = 0; i < s1.length(); i++) {
            if (!s1Matched[i]) continue;
            while (!s2Matched[k]) k++;
            if (s1.charAt(i) != s2.charAt(k)) transpositions++;
            k++;
        }

        double m = matches;
        return (m / s1.length() + m / s2.length() + (m - transpositions / 2.0) / m) / 3.0;
    }

    @Getter
    @AllArgsConstructor
    private enum TeamSide {
        RADIANT("Radiant", List.of("radiant", "light", "сяйво", "свет")),
        DIRE("Dire", List.of("dire", "dark", "пітьма", "тьма"));

        private String sideName;
        private List<String> aliases;

        public static String getSideNameByAlias(String alias) {
            for (TeamSide side : TeamSide.values()) {
                for (String al : side.getAliases()) {
                    if (al.equalsIgnoreCase(alias)) {
                        return side.getSideName();
                    }
                }
            }
            return null;
        }
    }
}