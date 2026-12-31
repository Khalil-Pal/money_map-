package com.jeib.i18n;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jeib.model.Digits;
import com.jeib.model.Money;
import com.jeib.model.SupportedCurrency;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class MessagesTest {

    @AfterEach
    void backToEnglish() {
        Messages.setLanguage(Language.ENGLISH); // other tests expect English
    }

    @Test
    void englishIsTheKeyAndPlaceholdersAreFilledIn() {
        assertEquals("Enter an amount.", Messages.t("Enter an amount."));
        assertEquals("$1.00 of $2.00", Messages.t("{0} of {1}", "$1.00", "$2.00"));
        assertEquals("Can't undo: x", Messages.t("Can't undo: {0}", "x")); // apostrophes need no escaping
        assertEquals("Not translated yet", Messages.t("Not translated yet"));
    }

    @Test
    void arabicTranslatesAndFallsBackToEnglish() {
        Messages.setLanguage(Language.ARABIC);

        assertEquals("أدخل مبلغًا.", Messages.t("Enter an amount."));
        assertEquals("حد طعام", Messages.t("{0} limit", "طعام"));
        assertEquals("Not translated yet", Messages.t("Not translated yet"));
        assertTrue(Messages.rightToLeft());
        assertEquals("ar", Messages.locale().getLanguage());
    }

    @Test
    void supportedSystemLanguagesAreUsedAndRussianIsLeftToRight() {
        assertEquals(Language.RUSSIAN, Language.forLocale(Locale.forLanguageTag("ru-RU")));
        assertEquals(Language.ARABIC, Language.forLocale(Locale.forLanguageTag("ar-PS")));
        assertEquals(Language.ENGLISH, Language.forLocale(Locale.forLanguageTag("en-GB")));
        assertEquals(Language.FRENCH, Language.forLocale(Locale.FRENCH));
        assertEquals(Language.SPANISH, Language.forLocale(Locale.forLanguageTag("es-MX")));
        assertEquals(Language.TURKISH, Language.forLocale(Locale.forLanguageTag("tr-TR")));
        assertEquals(Language.ENGLISH, Language.forLocale(Locale.JAPANESE));
        Messages.setLanguage(Language.RUSSIAN);
        assertEquals("Календарь", Messages.t("Calendar"));
        assertFalse(Messages.rightToLeft());
    }

    @Test
    void amountsStayInOnePieceInsideArabicText() {
        assertEquals("$300.00", SupportedCurrency.USD.format(30_000)); // English: untouched

        Messages.setLanguage(Language.ARABIC);
        String wrapped = SupportedCurrency.USD.format(30_000);

        assertEquals("‪$300.00‬", wrapped); // left-to-right embedding
        assertFalse(SupportedCurrency.USD.formatPlain(30_000).contains("‪"));
    }

    @Test
    void defaultCategoriesShowInTheLanguageUntilRenamed() {
        String food = "a87a6066-c95c-48d4-b8c7-849a88bcab1f";
        assertEquals("Food", DefaultCategories.displayName(food, "Food"));

        Messages.setLanguage(Language.ARABIC);
        assertEquals("طعام", DefaultCategories.displayName(food, "Food"));
        assertEquals("Groceries", DefaultCategories.displayName(food, "Groceries")); // renamed: as typed
        assertEquals("Coffee", DefaultCategories.displayName("some-other-id", "Coffee"));
    }

    @Test
    void arabicDigitsAreAccepted() {
        assertEquals("250.5", Digits.normalize("٢٥٠٫٥"));
        assertEquals("1250", Digits.normalize("١٬٢٥٠"));
        assertEquals("300", Digits.normalize("۳۰۰")); // Persian keyboard
        assertEquals("abc 12", Digits.normalize("abc 12"));
        assertEquals(25_050, Money.parseMinorUnits("٢٥٠٫٥"));
    }
}
