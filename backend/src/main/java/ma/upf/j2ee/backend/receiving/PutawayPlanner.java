package ma.upf.j2ee.backend.receiving;

import ma.upf.j2ee.backend.catalog.CatalogException;
import ma.upf.j2ee.backend.domain.TypeEmplacement;

import java.util.*;
import static ma.upf.j2ee.backend.receiving.Receiving.Placement;

/** Local simulation. Every line consumes capacity before planning the next line. */
final class PutawayPlanner {
    record Demand(long line, TypeEmplacement type, int quantity, long volume, long weight) {}
    record Slot(long id, String path, TypeEmplacement type, long volume, long weight, boolean occupiedByClient) {}

    static List<Placement> plan(List<Demand> demands, List<Slot> available, long remainingLocations) {
        var slots = new ArrayList<>(available);
        var result = new ArrayList<Placement>();
        for (var demand : demands) {
            int remaining = demand.quantity();
            // Reuse locations already counted against this client's contract first.
            slots.sort(Comparator.comparing(Slot::occupiedByClient).reversed().thenComparingLong(Slot::id));
            for (int i = 0; i < slots.size() && remaining > 0; i++) {
                var slot = slots.get(i);
                if (slot.type() != demand.type() || (!slot.occupiedByClient() && remainingLocations <= 0)) continue;
                long fits = Math.min(slot.volume() / demand.volume(), slot.weight() / demand.weight());
                if (fits <= 0) continue;
                int units = (int) Math.min(fits, remaining);
                if (!slot.occupiedByClient()) remainingLocations--;
                remaining -= units;
                result.add(new Placement(demand.line(), slot.id(), slot.path(), units));
                slots.set(i, new Slot(slot.id(), slot.path(), slot.type(), slot.volume() - demand.volume() * units,
                        slot.weight() - demand.weight() * units, true));
                if (result.size() > 500) throw new CatalogException(409, "Split this delivery into smaller notices.");
            }
            if (remaining > 0) {
                throw new CatalogException(409, "No complete putaway plan. Check unblocked " + demand.type()
                        + " capacity and the client's location limit.");
            }
        }
        return List.copyOf(result);
    }
}
