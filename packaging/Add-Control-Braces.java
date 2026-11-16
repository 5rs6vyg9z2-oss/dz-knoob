import com.sun.source.tree.*;
import com.sun.source.util.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

import javax.tools.*;

/** Acrescenta blocos aos corpos de controle usando a árvore sintática do compilador. */
class AddControlBraces {
    public static void main(String[] args) throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new IllegalStateException("Execute com um JDK.");
        }
        int changed = 0;
        for (String filename : args) {
            Path file = Path.of(filename);
            String source = Files.readString(file, StandardCharsets.UTF_8);
            try (StandardJavaFileManager files =
                    compiler.getStandardFileManager(null, null, StandardCharsets.UTF_8)) {
                DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
                JavacTask task =
                        (JavacTask)
                                compiler.getTask(
                                        null,
                                        files,
                                        diagnostics,
                                        List.of("-proc:none", "--release", "17"),
                                        null,
                                        files.getJavaFileObjects(file));
                List<CompilationUnitTree> units = new ArrayList<>();
                task.parse().forEach(units::add);
                if (diagnostics.getDiagnostics().stream()
                        .anyMatch(d -> d.getKind() == Diagnostic.Kind.ERROR)) {
                    throw new IllegalArgumentException("Não foi possível analisar " + filename);
                }
                SourcePositions positions = Trees.instance(task).getSourcePositions();
                TreeMap<Integer, StringBuilder> insertions =
                        new TreeMap<>(Comparator.reverseOrder());
                for (CompilationUnitTree unit : units) {
                    new TreeScanner<Void, Void>() {
                        private void wrap(StatementTree statement) {
                            if (statement == null || statement instanceof BlockTree) {
                                return;
                            }
                            int start = (int) positions.getStartPosition(unit, statement);
                            int end = (int) positions.getEndPosition(unit, statement);
                            if (start < 0 || end < start) {
                                throw new IllegalStateException("Posição inválida em " + filename);
                            }
                            insertions
                                    .computeIfAbsent(start, ignored -> new StringBuilder())
                                    .append("{\n");
                            insertions
                                    .computeIfAbsent(end, ignored -> new StringBuilder())
                                    .append("\n}");
                        }

                        @Override
                        public Void visitIf(IfTree node, Void unused) {
                            wrap(node.getThenStatement());
                            if (!(node.getElseStatement() instanceof IfTree)) {
                                wrap(node.getElseStatement());
                            }
                            return super.visitIf(node, unused);
                        }

                        @Override
                        public Void visitForLoop(ForLoopTree node, Void unused) {
                            wrap(node.getStatement());
                            return super.visitForLoop(node, unused);
                        }

                        @Override
                        public Void visitEnhancedForLoop(EnhancedForLoopTree node, Void unused) {
                            wrap(node.getStatement());
                            return super.visitEnhancedForLoop(node, unused);
                        }

                        @Override
                        public Void visitWhileLoop(WhileLoopTree node, Void unused) {
                            wrap(node.getStatement());
                            return super.visitWhileLoop(node, unused);
                        }

                        @Override
                        public Void visitDoWhileLoop(DoWhileLoopTree node, Void unused) {
                            wrap(node.getStatement());
                            return super.visitDoWhileLoop(node, unused);
                        }
                    }.scan(unit, null);
                }
                if (!insertions.isEmpty()) {
                    StringBuilder result = new StringBuilder(source);
                    insertions.forEach((offset, insertion) -> result.insert(offset, insertion));
                    Files.writeString(file, result, StandardCharsets.UTF_8);
                    changed++;
                }
            }
        }
        System.out.println("Arquivos com blocos de controle organizados: " + changed);
    }
}
