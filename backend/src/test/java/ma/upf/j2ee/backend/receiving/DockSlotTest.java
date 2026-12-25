package ma.upf.j2ee.backend.receiving;

import ma.upf.j2ee.backend.domain.DockSlot;
import org.junit.jupiter.api.Test;
import java.time.*;
import static org.junit.jupiter.api.Assertions.*;

class DockSlotTest {
    private DockSlot slot(int end) {
        return new DockSlot("a-01", LocalDate.of(2030, 6, 10), LocalTime.NOON,
                LocalTime.of(end, 0), "Transit", "carrier@example.test");
    }

    @Test void onlyOneReminderDuringTheLastHour() {
        var slot = slot(13);
        assertEquals("A-01", slot.dock());
        assertFalse(slot.reminderDue(slot.start().minusSeconds(3601)));
        assertTrue(slot.reminderDue(slot.start().minusSeconds(3600)));
        assertFalse(slot.reminderDue(slot.start()));
        slot.markSent(slot.start().minusSeconds(1800));
        assertFalse(slot.reminderDue(slot.start().minusSeconds(5)));
    }

    @Test void rejectsEmptyAndReversedIntervals() {
        assertThrows(IllegalArgumentException.class, () -> slot(12));
        assertThrows(IllegalArgumentException.class, () -> slot(11));
    }
}
