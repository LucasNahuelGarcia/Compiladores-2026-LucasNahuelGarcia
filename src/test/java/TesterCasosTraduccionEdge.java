package minijavaCompiler;

import analizadorLexico.AnalizadorLexico;
import analizadorSemantico.TablaSimbolos;
import analizadorSintactico.Inicial;
import sourcemanager.SourceManagerImpl;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.Assert.assertTrue;

public class TesterCasosTraduccionEdge {
    @Test
    public void expresionesAnidadasYIfWhile() throws Exception {
        validarValido("class Init { static void main() { var i = 1; while (i < 3) { i = i + 1; } if (i == 3) debugPrint(i); } }");
    }

    @Test
    public void localesScopeRetornoParametrico() throws Exception {
        validarValido("class Aa { int suma(int x) { var y = x + 2; return y; } } class Init { static void main() { var a = new Aa(); debugPrint(a.suma(4)); } }");
    }

    @Test
    public void postfijoIncremento() throws Exception {
        validarValido("class Init { static void main() { var i = 1; i++; debugPrint(i); } }");
    }

    @Test
    public void forClasico() throws Exception {
        validarValido("class Init { static void main() { var i = 0; for (; i < 3; i++) { debugPrint(i); } } }");
    }

    @Test
    public void herenciaYOverride() throws Exception {
        validarValido("class Aa { int x; void f() { x = 1; } } class Bb extends Aa { void f() { x = 2; } } class Init { static void main() { var b = new Bb(); b.f(); debugPrint(b.x); } }");
    }

    private void validarValido(String fuente) throws Exception {
        Path input = Files.createTempFile("mini-valid-", ".java");
        Files.writeString(input, fuente, StandardCharsets.UTF_8);
        SourceManagerImpl sm = new SourceManagerImpl();
        sm.open(input.toString());
        try {
            TablaSimbolos ts = new Inicial().parse(new AnalizadorLexico(sm));
            ts.chequearDeclaraciones();
            assertTrue(ts.getErrores().isEmpty());
        } finally {
            sm.close();
            Files.deleteIfExists(input);
        }
    }

    @Test
    public void todosLosCasosEdgeRecursos() throws Exception {
        for (String nombre : Arrays.asList(
                "edge-01-classic-local.java",
                "edge-02-control-flow.java",
                "edge-03-for.java",
                "edge-04-methods.java",
                "edge-05-inheritance.java")) {
            validarArchivoRecursos("resources/sinErrores/" + nombre);
        }
    }

    private void validarArchivoRecursos(String ruta) throws Exception {
        Path input = Path.of(ruta);
        SourceManagerImpl sm = new SourceManagerImpl();
        sm.open(input.toString());
        try {
            TablaSimbolos ts = new Inicial().parse(new AnalizadorLexico(sm));
            ts.chequearDeclaraciones();
            assertTrue(ruta + " debería ser válido", ts.getErrores().isEmpty());
        } finally {
            sm.close();
        }
    }

    @Test
    public void logrosPostfixForAtributosRecursos() throws Exception {
        for (String nombre : Arrays.asList(
                "achievement-01-postfix-local.java",
                "achievement-02-for-classic.java",
                "achievement-03-init-attributes.java")) {
            validarArchivoRecursos("resources/sinErrores/" + nombre);
        }
    }
}
