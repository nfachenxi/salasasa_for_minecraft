package cn.salasasa.local;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Comparator;
import java.util.RandomAccess;

/** Rules use deal order. A manual arrangement keeps references to the physical copies. */
final class LocalHand extends AbstractList<Integer> implements RandomAccess {
    private record Copy(int face, int id) {}

    private final List<Copy> copies = new ArrayList<>();
    private List<Copy> arrangement;
    private List<Copy> openingCopies = List.of();
    private int revision;
    private int nextId;

    @Override public Integer get(int index) { return copies.get(index).face(); }
    @Override public int size() { return copies.size(); }

    @Override
    public void add(int index, Integer face) {
        var copy = new Copy(face, ++nextId);
        copies.add(index, copy);
        if (arrangement != null) arrangement.add(copy);
        revision++;
        modCount++;
    }

    @Override
    public Integer remove(int index) {
        var copy = copies.remove(index);
        if (arrangement != null) arrangement.remove(copy);
        revision++;
        modCount++;
        return copy.face();
    }

    @Override
    public Integer set(int index, Integer face) {
        // A face replacement creates a new copy. Sorting must keep the original copies.
        var old = copies.get(index);
        if (old.face() != face) {
            var copy = new Copy(face, ++nextId);
            copies.set(index, copy);
            if (arrangement != null) arrangement.set(arrangement.indexOf(old), copy);
            revision++;
        }
        return old.face();
    }

    @Override
    public void clear() {
        copies.clear();
        arrangement = null;
        openingCopies = List.of();
        revision++;
        modCount++;
    }

    int revision() { return revision; }

    List<Integer> copyIds() { return copies.stream().map(Copy::id).toList(); }

    void sortStanding(int count, Comparator<Integer> order) {
        var standing = copies.subList(0, count);
        var before = List.copyOf(standing);
        standing.sort(Comparator.comparing(Copy::face, order));
        if (!before.equals(standing)) revision++;
    }

    List<Integer> order() {
        return arrangement == null ? List.of() : arrangement.stream().map(copies::indexOf).toList();
    }

    boolean isAutomatic() {
        return arrangement == null;
    }

    void arrange(List<Integer> order) {
        arrangement = new ArrayList<>(order.stream().map(copies::get).toList());
        revision++;
    }

    void rememberOpeningCopies() {
        openingCopies = List.copyOf(copies);
    }

    /** Project the live arrangement onto the copies that will be dealt again. */
    List<Integer> openingOrder(List<Integer> previous) {
        if (arrangement == null) return List.of();
        var order = new ArrayList<Integer>();
        for (var copy : arrangement) {
            int index = openingCopies.indexOf(copy);
            if (index >= 0) order.add(index);
        }
        // Spent copies return on a redeal. Reinsert them without reordering the survivors.
        if (previous != null && previous.size() == openingCopies.size()) {
            for (int slot = 0; slot < previous.size(); slot++) {
                int index = previous.get(slot);
                if (index >= 0 && index < openingCopies.size() && !order.contains(index))
                    order.add(Math.min(slot, order.size()), index);
            }
        }
        for (int index = 0; index < openingCopies.size(); index++)
            if (!order.contains(index)) order.add(index);
        return order;
    }

    /** Restore a previously saved permutation against the freshly dealt copies. */
    boolean restoreOrder(List<Integer> order) {
        if (order == null || order.isEmpty() || order.size() != copies.size()) return false;
        var seen = new HashSet<Integer>();
        for (Integer index : order)
            if (index == null || index < 0 || index >= copies.size() || !seen.add(index)) return false;
        arrangement = new ArrayList<>(order.stream().map(copies::get).toList());
        revision++;
        return true;
    }

    void automatic() {
        if (arrangement == null) return;
        arrangement = null;
        revision++;
    }

}
