package com.scorenow.scorenow_api.external.betsapi.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record BetsScorePair(int home, int away) {

    private static final Pattern SCORE = Pattern.compile("([0-9]+)\\s*-\\s*([0-9]+)");

    public record PeriodScore(String home, String away) {
        @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
        public static PeriodScore from(JsonNode node) {
            return new PeriodScore(scoreValue(node.path("home")), scoreValue(node.path("away")));
        }

        private static String scoreValue(JsonNode value) {
            return value.isIntegralNumber() || value.isTextual() ? value.asText() : null;
        }

        public BetsScorePair toPair() {
            return home == null || away == null ? null : parse(home + "-" + away);
        }
    }

    public static BetsScorePair parse(String ss) {
        if (ss == null) {
            return null;
        }

        Matcher matcher = SCORE.matcher(ss.strip());
        if (!matcher.matches()) {
            return null;
        }

        try {
            return new BetsScorePair(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
