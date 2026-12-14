package emberforge.keyall;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WeightedPickerTest {

    private static WeightedPicker<String> crates() {
        WeightedPicker<String> picker = new WeightedPicker<>();
        picker.add("common", 60);
        picker.add("mythic", 30);
        picker.add("bliss", 10);
        return picker;
    }

    @Test
    void picksByRollBoundaries() {
        WeightedPicker<String> picker = crates();
        assertEquals("common", picker.pickAt(0));
        assertEquals("common", picker.pickAt(0.5999));
        assertEquals("mythic", picker.pickAt(0.6));
        assertEquals("mythic", picker.pickAt(0.8999));
        assertEquals("bliss", picker.pickAt(0.9));
        assertEquals("bliss", picker.pickAt(0.999999));
    }

    @Test
    void clampsOddRolls() {
        WeightedPicker<String> picker = crates();
        assertEquals("common", picker.pickAt(-1));
        assertEquals("common", picker.pickAt(Double.NaN));
        assertEquals("bliss", picker.pickAt(1));
        assertEquals("bliss", picker.pickAt(5));
    }

    @Test
    void weightsDontNeedToAddUpTo100() {
        WeightedPicker<String> picker = new WeightedPicker<>();
        picker.add("a", 1);
        picker.add("b", 3);
        assertEquals(25, picker.percent("a"), 1e-9);
        assertEquals(75, picker.percent("b"), 1e-9);
        assertEquals(0, picker.percent("missing"));
        assertEquals("a", picker.pickAt(0.2499));
        assertEquals("b", picker.pickAt(0.25));
    }

    @Test
    void rejectsBadWeights() {
        WeightedPicker<String> picker = new WeightedPicker<>();
        assertFalse(picker.add("zero", 0));
        assertFalse(picker.add("negative", -5));
        assertFalse(picker.add("nan", Double.NaN));
        assertFalse(picker.add("inf", Double.POSITIVE_INFINITY));
        assertFalse(picker.add(null, 5));
        assertTrue(picker.isEmpty());
        assertThrows(IllegalStateException.class, () -> picker.pickAt(0.5));
        assertTrue(picker.add("ok", 0.5));
        assertEquals("ok", picker.pickAt(0.99));
    }

    @Test
    void distributionMatchesChances() {
        WeightedPicker<String> picker = crates();
        Random random = new Random(42);
        Map<String, Integer> counts = new HashMap<>();
        int rolls = 200_000;
        for (int i = 0; i < rolls; i++) {
            counts.merge(picker.pick(random), 1, Integer::sum);
        }
        assertEquals(0.60, counts.get("common") / (double) rolls, 0.01);
        assertEquals(0.30, counts.get("mythic") / (double) rolls, 0.01);
        assertEquals(0.10, counts.get("bliss") / (double) rolls, 0.01);
    }
}
