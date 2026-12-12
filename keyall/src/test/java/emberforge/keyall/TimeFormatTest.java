package emberforge.keyall;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TimeFormatTest {

    @Test
    void formats() {
        assertEquals("0s", TimeFormat.format(0));
        assertEquals("0s", TimeFormat.format(-3));
        assertEquals("10s", TimeFormat.format(10));
        assertEquals("1m", TimeFormat.format(60));
        assertEquals("5m", TimeFormat.format(300));
        assertEquals("1m 30s", TimeFormat.format(90));
        assertEquals("1h", TimeFormat.format(3600));
        assertEquals("1h 1m 1s", TimeFormat.format(3661));
    }

    @Test
    void rewardFillsPlaceholders() {
        Reward reward = new Reward("common", "&fCommon Key",
                List.of("/corecrates keygive %player% common_crate 1", "say %uuid%"));
        assertEquals(List.of("corecrates keygive Steve common_crate 1", "say abc"),
                reward.commandsFor("Steve", "abc"));
    }
}
