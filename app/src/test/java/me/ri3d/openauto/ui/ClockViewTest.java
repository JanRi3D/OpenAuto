package me.ri3d.openauto.ui;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.Locale;

public class ClockViewTest {
    private static final Date DAY = new GregorianCalendar(2026, 11, 23).getTime();

    private static String longest(String language) {
        return new SimpleDateFormat(ClockView.datePatterns(language)[0], new Locale(language)).format(DAY);
    }

    @Test public void everyLanguageWritesTheDateItsOwnWay() {
        assertEquals("Wednesday, December 23", longest("en"));
        assertEquals("Mittwoch, 23. Dezember", longest("de"));
        assertEquals("mercredi 23 décembre", longest("fr"));
        assertEquals("miércoles, 23 de diciembre", longest("es"));
        assertEquals("mercoledì 23 dicembre", longest("it"));
        assertEquals("quarta-feira, 23 de dezembro", longest("pt"));
        assertEquals("woensdag 23 december", longest("nl"));
        assertEquals("środa, 23 grudnia", longest("pl"));
    }
}
