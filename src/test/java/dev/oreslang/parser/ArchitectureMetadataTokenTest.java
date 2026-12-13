package dev.oreslang.parser;

import java.util.*;
import java.util.regex.Pattern;
import static dev.oreslang.parser.Token.Type.*;

/** Standalone synthetic token checks. This tokenizer is test-only. */
public final class ArchitectureMetadataTokenTest {
    private static List<Token> tokens(String s) {
        var out = new ArrayList<Token>();
        var matcher = Pattern.compile("\\s+|->|[A-Za-z_][A-Za-z0-9_]*|[:;]").matcher(s);
        int pos = 0;
        while (matcher.find()) {
            if (matcher.start() != pos) throw new IllegalArgumentException("test fixture syntax");
            pos = matcher.end();
            String w = matcher.group();
            if (w.isBlank()) continue;
            Token.Type kind = switch (w) {
                case "define" -> DEFINE; case "pub" -> PUB; case "as" -> AS; case "end" -> END;
                case "->" -> ARROW; case ":" -> COLON; case ";" -> SEMICOLON; default -> IDENT;
            };
            out.add(new Token(kind,w,1,pos));
        }
        if (pos != s.length()) throw new IllegalArgumentException("test fixture suffix");
        out.add(new Token(EOF,"",1,pos+1)); return out;
    }
    private static String parse(String s) { return ArchitectureMetadata.canonicalTokens(tokens(s)); }
    private static int count;
    private static void check(boolean b) { if (!b) throw new AssertionError("architecture metadata check"); count++; }
    private static void reject(String s) {
        boolean rejected = false;
        try { parse(s); } catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected);
    }
    public static void main(String[] args) {
        count = 0;
        String a = parse("define architecture Empty as end");
        check(a.equals(parse("define arch Empty as end")));
        check(!a.equals(parse("define arch Different as end")));
        check(a.equals("{\"version\":1,\"complete\":false,\"declarations\":[{\"kind\":\"architecture\",\"name\":\"Empty\",\"pub\":false,\"components\":[],\"edges\":[],\"claims\":[]}]}"));
        check(parse("define topic Event as payload: int; end").equals("{\"version\":1,\"complete\":false,\"declarations\":[{\"kind\":\"topic\",\"name\":\"Event\",\"pub\":false,\"payload\":\"int\"}]}"));
        check(parse("define deployment Local as architecture: Empty; end define arch Empty as end").contains("{\"kind\":\"deployment\",\"name\":\"Local\",\"pub\":false,\"architecture\":\"Empty\"}"));
        String x = "define arch X as component A: ActorA; component B: ActorB; dependency A -> B: communication; require A reaches B; end";
        String y = "define architecture X as require A reaches B; dependency A -> B: communication; component B: ActorB; component A: ActorA; end";
        check(parse(x).equals(parse(y)));
        check(parse(x).equals("{\"version\":1,\"complete\":false,\"declarations\":[{\"kind\":\"architecture\",\"name\":\"X\",\"pub\":false,\"components\":[{\"name\":\"A\",\"type\":\"ActorA\"},{\"name\":\"B\",\"type\":\"ActorB\"}],\"edges\":[{\"from\":\"A\",\"to\":\"B\",\"kind\":\"communication\"}],\"claims\":[{\"kind\":\"require_path\",\"from\":\"A\",\"to\":\"B\"}]}]}"));
        check(parse("define pub arch X as end").contains("\"pub\":true"));
        for (String s : List.of("define architecture Empty as end define arch Empty as end",
                "define deployment Local as architecture: Missing; end","define architecture Empty as",
                "define topic X as payload: int end","define arch X as component A: T; component A: U; end",
                "define arch X as dependency A -> B: communication; end",
                "define arch X as component A: T; component B: T; dependency A -> B: invalid; end",
                "define arch X as component A: T; component B: T; dependency A -> B: build; dependency A -> B: build; end",
                "define arch X as component A: T; require A reaches A; end",
                "define arch X as component A: T; component B: T; require A reaches B only_through A; end",
                "define topic X as payload: int; end define deployment Y as architecture: X; end",
                "define actor X as end","define arch X as component A: T end")) reject(s);
        System.out.println("Architecture token assertions passed: " + count);
    }
}
