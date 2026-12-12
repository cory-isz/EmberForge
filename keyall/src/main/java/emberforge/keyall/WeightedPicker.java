package emberforge.keyall;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Picks one item at random, where each item's chance is its weight divided by the total.
 * Weights don't have to add up to 100. Items with a weight of 0, below 0, NaN or infinite are left out.
 */
public final class WeightedPicker<T> {

    private final List<T> items = new ArrayList<>();
    private final List<Double> weights = new ArrayList<>();
    private double[] cumulative = new double[0];
    private double total;

    /** Adds an item. Returns false (and adds nothing) when the weight can't be used. */
    public boolean add(T item, double weight) {
        if (item == null || !Double.isFinite(weight) || weight <= 0) {
            return false;
        }
        items.add(item);
        weights.add(weight);
        total += weight;
        cumulative = new double[weights.size()];
        double running = 0;
        for (int i = 0; i < weights.size(); i++) {
            running += weights.get(i);
            cumulative[i] = running;
        }
        return true;
    }

    public boolean isEmpty() {
        return items.isEmpty();
    }

    public int size() {
        return items.size();
    }

    public List<T> items() {
        return Collections.unmodifiableList(items);
    }

    public double total() {
        return total;
    }

    /** The item's chance as a percent (0-100), or 0 if it isn't in the picker. */
    public double percent(T item) {
        int index = items.indexOf(item);
        return index < 0 ? 0 : weights.get(index) * 100.0 / total;
    }

    public T pick(Random random) {
        return pickAt(random.nextDouble());
    }

    /** Picks using a roll from 0 (inclusive) to 1 (exclusive). Rolls outside that range are clamped. */
    public T pickAt(double roll) {
        if (items.isEmpty()) {
            throw new IllegalStateException("No items to pick from");
        }
        if (!(roll > 0)) { // also catches NaN
            roll = 0;
        }
        double target = roll * total;
        // first index whose running total is above the target
        int low = 0;
        int high = cumulative.length - 1;
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (cumulative[mid] > target) {
                high = mid;
            } else {
                low = mid + 1;
            }
        }
        return items.get(low); // a roll of 1 or more lands on the last item
    }
}
