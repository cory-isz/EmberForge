package emberforge.keyall;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RewardTest {

    @Test
    void atAllBecomesThePlayerAsAWholeWordOnly() {
        Reward reward = new Reward("prime", "Prime", List.of(
                "/corecrates keygive prime_crate @a 1",
                "say @a",
                "say @all mail@a.com @a.",
                "give %player% stone %uuid%"));
        assertEquals(List.of(
                "corecrates keygive prime_crate Steve 1",
                "say Steve",
                "say @all mail@a.com @a.",
                "give Steve stone u-1"), reward.commandsFor("Steve", "u-1"));
    }

    @Test
    void namesWithRegexCharactersAreKeptAsIs() {
        Reward reward = new Reward("x", "X", List.of("keygive x @a 1"));
        assertEquals(List.of("keygive x a$1\\b 1"), reward.commandsFor("a$1\\b", "u"));
    }
}
