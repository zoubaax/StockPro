package ma.upf.j2ee.backend.packing;

import ma.upf.j2ee.backend.domain.Colis;
import org.junit.jupiter.api.Test;
import java.util.*;
import static ma.upf.j2ee.backend.packing.PackingService.*;
import static org.junit.jupiter.api.Assertions.*;

class PackingTest {
    private boolean valid(long expected, long measured) {
        return new WithinTolerance.Check().isValid(new WithinTolerance.Weight(expected, measured), null);
    }

    @Test void acceptsBothBoundariesWithoutRounding() {
        assertTrue(valid(1000, 950));
        assertTrue(valid(1000, 1050));
        assertFalse(valid(1000, 949));
        assertFalse(valid(1000, 1051));
        assertFalse(valid(19, 20));
        assertTrue(valid(Long.MAX_VALUE, Long.MAX_VALUE));
        assertFalse(valid(Long.MAX_VALUE, 1));
    }

    @Test void mixedClassesRequireExplicitCompatibilityInEitherDirection() {
        var contents = List.of(new Colis.Content(1, 1, 10, " b "), new Colis.Content(2, 1, 10, "A"));
        assertTrue(hazardIssue(contents, Map.of()).contains("Unverified"));
        assertTrue(hazardIssue(contents, Map.of(new Classes("A", "B"), false)).contains("Incompatible"));
        assertNull(hazardIssue(contents, Map.of(new Classes("B", "A"), true)));
        assertNull(hazardIssue(List.of(contents.getFirst(), new Colis.Content(3, 1, 10, null)), Map.of()));
    }
}
