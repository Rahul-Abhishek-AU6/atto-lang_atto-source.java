package dev.oreslang.parser;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

public final class ArchitectureMetadataInspectionTest {
    @Test void syntheticTokenControls() { ArchitectureMetadataTokenTest.main(new String[0]); }
    @Test void compilerLexerPreview() {
        String a = ArchitectureMetadataInspection.inspect("define architecture Empty as end");
        assertEquals(a, ArchitectureMetadataInspection.inspect("/* alias */ define arch Empty as end"));
        assertNotEquals(a, ArchitectureMetadataInspection.inspect("define arch Different as end"));
        assertTrue(a.contains("\"complete\":false"));
        assertTrue(ArchitectureMetadataInspection.inspect("define topic Event as payload: int; end").contains("\"payload\":\"int\""));
        assertTrue(ArchitectureMetadataInspection.inspect("define arch Empty as end define deployment Local as architecture: Empty; end").contains("\"architecture\":\"Empty\""));
        for (String s : new String[]{"define architecture Empty as end define arch Empty as end","define deployment Local as architecture: Missing; end","define architecture Empty as","define topic Event as payload: int; end unexpected","define arch X as component A: T; dependency A -> B: communication; end","define arch susp as end"})
            assertThrows(IllegalArgumentException.class, () -> ArchitectureMetadataInspection.inspect(s));
    }
}
