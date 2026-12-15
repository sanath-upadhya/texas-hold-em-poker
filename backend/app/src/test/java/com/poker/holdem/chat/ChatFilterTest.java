package com.poker.holdem.chat;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ChatFilterTest {

    @Test
    void masksSwearWordsWhateverTheCase() {
        assertThat(ChatFilter.mask("what the FUCK")).isEqualTo("what the ****");
        assertThat(ChatFilter.mask("Shit, again")).isEqualTo("****, again");
    }

    @Test
    void catchesLongerFormsAndSpacedLetters() {
        assertThat(ChatFilter.mask("fucking river")).isEqualTo("******* river");
        assertThat(ChatFilter.mask("f.u.c.k this")).isEqualTo("*.*.*.* this");
        assertThat(ChatFilter.mask("fuuuck")).isEqualTo("******");
    }

    @Test
    void leavesInnocentWordsAlone() {
        String clean = "Classic Dickens, cocktail, Scunthorpe, assassin, nice hand gg";
        assertThat(ChatFilter.mask(clean)).isEqualTo(clean);
    }

    @Test
    void wholeWordsOnlyMatchWhole() {
        assertThat(ChatFilter.mask("what a prick")).isEqualTo("what a *****");
        assertThat(ChatFilter.mask("prickly pear")).isEqualTo("prickly pear");
    }

    @Test
    void cleanTurnsLineBreaksIntoSpacesAndTrims() {
        assertThat(TableChat.clean("  hi\nthere\t\u0007 ")).isEqualTo("hi there");
        assertThat(TableChat.clean(null)).isEmpty();
    }
}
