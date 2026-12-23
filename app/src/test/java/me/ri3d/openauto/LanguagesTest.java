package me.ri3d.openauto;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.io.File;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;

/** Lint reports single texts that are missing. This finds a language that is offered but not there, or the other way round. */
public class LanguagesTest {
    @Test public void everyLanguageHasTextsAndAName() {
        assertEquals(LocalizedActivity.LANGUAGES.length, LocalizedActivity.LANGUAGE_NAMES.length);
        Set<String> offered = new TreeSet<>(Arrays.asList(LocalizedActivity.LANGUAGES));
        offered.remove("");
        offered.remove("en");
        for (String res : new String[]{"src/main/res", "src/carplay/res"}) {
            Set<String> translated = new TreeSet<>();
            for (String folder : new File(res).list()) {
                if (folder.matches("values-[a-z]{2}")) translated.add(folder.substring(7));
            }
            assertEquals(res, offered, translated);
        }
    }
}
