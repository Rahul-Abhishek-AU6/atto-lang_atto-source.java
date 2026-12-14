package dev.oreslang;

import dev.oreslang.compiler.OresCompiler;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.Source;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(30)
final class CountedReadyBoundaryGuestTest {
    // Source generated from the checked shared corpus by the carrier.
    @Test void exactBoundaryGuestCorpus() throws Exception {
        var root = java.nio.file.Path.of(System.getProperty("atto.counted.boundary.dir", "target/counted-boundary"));
        for (String id : new String[]{"signed-minimum","grouped-zero","sixteen-fair"}) {
            String source = java.nio.file.Files.readString(root.resolve(id+".atto"));
            try (var context = Context.newBuilder(OresLanguage.ID).allowAllAccess(false).build()) {
                assertEquals(42L, context.eval(Source.newBuilder(OresLanguage.ID, source,id+".atto")
                    .mimeType(OresLanguage.MIME_TYPE).buildLiteral()).asLong(),id);
            }
            System.out.println("COUNTED_BOUNDARY_PASS "+id);
        }
        for (String id : new String[]{"grouped-negative-count","grouped-count-seventeen","above-signed-maximum","below-signed-minimum"}) {
            String source = java.nio.file.Files.readString(root.resolve(id+".atto"));
            assertThrows(IllegalArgumentException.class,()->OresCompiler.parseAndTypeCheck(source),id);
            System.out.println("COUNTED_BOUNDARY_PASS "+id);
        }
    }
}
