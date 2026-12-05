package cz.cvut.fel.foodrag.answer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks the EANs the model cited in its answer against the products it was given.
 *
 * A citation is a number of 8 to 14 digits inside square brackets, for example [4056489633969].
 * Other characters inside the brackets are ignored, so "[N4056489156192]" counts as 4056489156192,
 * and one pair of brackets may hold several EANs. Short numbers such as [1] are not citations.
 */
public final class CitationChecker {

    private static final Pattern BRACKETS = Pattern.compile("\\[([^\\]]*)\\]");
    private static final Pattern EAN = Pattern.compile("\\d{8,14}");

    private CitationChecker() {
    }

    /**
     * @param answer     the text written by the model
     * @param sourceEans EANs of the products the model was given
     * @return valid: cited EANs that are among the sources; invalid: cited EANs that are not (made up or mistyped)
     */
    public static Citations check(String answer, Collection<String> sourceEans) {
        Set<String> valid = new LinkedHashSet<>();
        Set<String> invalid = new LinkedHashSet<>();
        Matcher brackets = BRACKETS.matcher(answer == null ? "" : answer);
        while (brackets.find()) {
            Matcher ean = EAN.matcher(brackets.group(1));
            while (ean.find()) {
                String cited = ean.group();
                if (sourceEans.contains(cited)) {
                    valid.add(cited);
                } else {
                    invalid.add(cited);
                }
            }
        }
        return new Citations(new ArrayList<>(valid), new ArrayList<>(invalid));
    }

    public record Citations(List<String> valid, List<String> invalid) {
    }
}
