package dev.oreslang.types;

import dev.oreslang.ast.Ast;
import dev.oreslang.parser.Parser;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Closed qualification subset, not general source admission. */
final class ClosedBufferedStdioV1 {
    private ClosedBufferedStdioV1() {}
    private static void require(boolean ok) {
        if (!ok) throw new IllegalArgumentException("BUFFERED_STDIO_CLOSED_PROFILE_UNSUPPORTED");
    }
    static void validate(TypeChecker.BufferedStdioParkingProof proof) {
        Ast.Program p = proof.program();
        require(p.namespace() == null && p.imports().isEmpty() && p.exports().isEmpty()
                && p.modules().size() == 1 && proof.size() > 0);
        var module = p.modules().getFirst();
        require(module.name().equals(Parser.ROOT_MODULE) && module.annotations().isEmpty()
                && module.contracts().isEmpty() && module.declarations().size() <= 32);
        Map<String, Ast.FunctionDecl> functions = new HashMap<>();
        for (var decl : module.declarations()) {
            require(decl instanceof Ast.FunctionDecl);
            var f = (Ast.FunctionDecl) decl;
            require(f.kind() == Ast.CallableKind.FNC && !f.async() && !f.suspends()
                    && !f.generator() && !f.structural() && !f.nonLexical() && !f.trapped()
                    && f.actorKind() == Ast.ActorKind.NONE && f.genericParameters().isEmpty()
                    && f.annotations().isEmpty() && f.effects().equals(Ast.EffectSpec.none())
                    && !Set.of("stdio", "process", "init").contains(f.name())
                    && functions.putIfAbsent(f.name(), f) == null);
            require(f.parameters().size() <= 8 && f.body().size() <= 256);
            require(f.returnType().equals(Ast.TypeRef.simple(f.name().equals("main") ? "int" : "void")));
            Set<String> params = new HashSet<>();
            for (var param : f.parameters()) {
                require(param.type().equals(Ast.TypeRef.simple("string"))
                        && !param.mutable() && !param.consuming() && !param.structural()
                        && !Set.of("stdio", "process").contains(param.name()) && params.add(param.name()));
            }
        }
        require(functions.containsKey("main") && functions.get("main").parameters().isEmpty());
        Map<String, Set<String>> edges = new HashMap<>();
        int sites = 0, statements = 0;
        for (var f : functions.values()) {
            Set<String> params = new HashSet<>();
            f.parameters().forEach(param -> params.add(param.name()));
            require(java.util.Collections.disjoint(params, functions.keySet()));
            Set<String> calls = new HashSet<>();
            edges.put(f.name(), calls);
            require(!f.body().isEmpty() && (statements += f.body().size()) <= 1024);
            for (int i = 0; i < f.body().size(); i++) {
                var stmt = f.body().get(i);
                if (stmt instanceof Ast.ReturnStmt ret) {
                    require(i == f.body().size() - 1);
                    if (f.name().equals("main")) require(ret.value() instanceof Ast.LiteralExpr lit
                            && lit.value() instanceof Number);
                    else require(ret.value() == null);
                    continue;
                }
                require(i < f.body().size() - 1 && stmt instanceof Ast.ExprStmt);
                var expr = ((Ast.ExprStmt) stmt).expression();
                require(expr instanceof Ast.CallExpr);
                var call = (Ast.CallExpr) expr;
                require(call.origin() == Ast.CallOrigin.DIRECT && !call.typeArgumentsPresent());
                for (var arg : call.arguments()) require(arg instanceof Ast.LiteralExpr lit && lit.value() instanceof String
                        || arg instanceof Ast.NameExpr name && params.contains(name.name()));
                if (proof.site(p, call) != null) {
                    require(call.arguments().size() == 1);
                    sites++;
                } else {
                    require(call.callee() instanceof Ast.NameExpr);
                    String target = ((Ast.NameExpr) call.callee()).name();
                    require(!target.equals("main") && functions.containsKey(target)
                            && functions.get(target).parameters().size() == call.arguments().size());
                    calls.add(target);
                }
            }
        }
        require(sites == proof.size());
        for (String root : edges.keySet()) acyclic(root, edges, new HashSet<>(), new HashSet<>());
    }
    private static void acyclic(String node, Map<String, Set<String>> edges, Set<String> active, Set<String> done) {
        if (done.contains(node)) return;
        require(active.add(node));
        for (String target : edges.get(node)) acyclic(target, edges, active, done);
        active.remove(node);
        done.add(node);
    }
}
