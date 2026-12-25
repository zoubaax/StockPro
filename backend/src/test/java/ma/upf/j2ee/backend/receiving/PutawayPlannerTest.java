package ma.upf.j2ee.backend.receiving;

import ma.upf.j2ee.backend.catalog.CatalogException;
import org.junit.jupiter.api.Test;
import java.util.List;

import static ma.upf.j2ee.backend.domain.TypeEmplacement.*;
import static ma.upf.j2ee.backend.receiving.PutawayPlanner.*;
import static ma.upf.j2ee.backend.receiving.Receiving.Placement;
import static org.junit.jupiter.api.Assertions.*;

class PutawayPlannerTest {
    @Test
    void splitsByBothVolumeAndWeightAndSkipsOtherTypes() {
        var slots = List.of(new Slot(1, "cold", FROID, 500, 500, true),
                new Slot(2, "light", RESERVE, 500, 20, false),
                new Slot(3, "small", RESERVE, 30, 500, false));
        var plan = plan(List.of(new Demand(1, RESERVE, 5, 10, 10)), slots, 2);
        assertEquals(List.of(new Placement(1, 2, "light", 2), new Placement(1, 3, "small", 3)), plan);
    }

    @Test
    void reusesExistingClientSpaceAtContractLimit() {
        var slots = List.of(new Slot(1, "free", RESERVE, 500, 500, false),
                new Slot(2, "used", RESERVE, 30, 30, true));
        assertEquals(2, plan(List.of(new Demand(1, RESERVE, 3, 10, 10)), slots, 0).getFirst().locationId());
        assertThrows(CatalogException.class, () -> plan(List.of(new Demand(1, RESERVE, 4, 10, 10)), slots, 0));
    }

    @Test
    void linesShareCapacityAndConsumeOnlyOneContractSlotPerLocation() {
        var slots = List.of(new Slot(1, "A", PICKING, 50, 50, false),
                new Slot(2, "B", PICKING, 50, 50, false));
        var line = new Demand(1, PICKING, 3, 10, 10);
        assertEquals(2, plan(List.of(line, new Demand(2, PICKING, 2, 10, 10)), slots, 1).size());
        assertThrows(CatalogException.class, () -> plan(List.of(line, new Demand(2, PICKING, 3, 10, 10)), slots, 1));
    }
}
