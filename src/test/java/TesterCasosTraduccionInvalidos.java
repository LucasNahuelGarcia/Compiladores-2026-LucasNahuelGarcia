package minijavaCompiler;

import analizadorLexico.AnalizadorLexico;
import analizadorLexico.ExcepcionLexica;
import analizadorSemantico.ExcepcionSemantica;
import analizadorSemantico.TablaSimbolos;
import analizadorSintactico.ExcepcionSintactica;
import analizadorSintactico.Inicial;
import sourcemanager.SourceManagerImpl;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.Assert.assertTrue;

public class TesterCasosTraduccionInvalidos {
    @Test
    public void atributoInexistente() throws Exception {
        assertFalla("class Init { static void main() { var a = new Aa(); debugPrint(a.x); } } class Aa { }");
    }

    @Test
    public void argumentoTipoIncompatible() throws Exception {
        assertFalla("class Aa { void f(int x) { } } class Init { static void main() { var a = new Aa(); a.f(true); } }");
    }

    @Test
    public void metodoRetornoFaltante() throws Exception {
        assertFalla("class Aa { int x; int x; } class Init { static void main() { } }");
    }

    @Test
    public void thisEnContextoEstatico() throws Exception {
        assertFalla("class Init { static void main() { debugPrint(this); } }");
    }

    @Test
    public void varNullNoInferible() throws Exception {
        assertFalla("class Init { static void main() { var x = null; } }");
    }

    @Test
    public void sintaxisSinPuntoYComa() throws Exception {
        assertFallaSintactico("class Init { static void main() { debugPrint(1) } }");
    }

    @Test
    public void lexemaInvalido() throws Exception {
        assertFallaLexico("class Init { static void main() { int x = 0; @ } }");
    }

    @Test
    public void todosLosCasosEdgeRecursosInvalidos() throws Exception {
        for (String nombre : Arrays.asList(
                "error-01-undefined-attribute.java",
                "error-02-argument-type.java",
                "error-03-static-this.java",
                "error-04-null-var.java",
                "error-05-missing-semicolon.java",
                "error-06-duplicate-attribute.java")) {
            validarArchivoRecursoInvalido("resources/conErrores/" + nombre);
        }
    }

    private void assertFalla(String fuente) throws Exception {
        Path input = Files.createTempFile("mini-invalid-", ".java");
        Files.writeString(input, fuente, StandardCharsets.UTF_8);
        SourceManagerImpl sm = new SourceManagerImpl();
        sm.open(input.toString());
        try {
            TablaSimbolos ts = new Inicial().parse(new AnalizadorLexico(sm));
            ts.chequearDeclaraciones();
            assertTrue(!ts.getErrores().isEmpty());
        } finally {
            sm.close();
            Files.deleteIfExists(input);
        }
    }

    private void assertFallaLexico(String fuente) throws Exception {
        Path input = Files.createTempFile("mini-invalid-lex-", ".java");
        Files.writeString(input, fuente, StandardCharsets.UTF_8);
        SourceManagerImpl sm = new SourceManagerImpl();
        sm.open(input.toString());
        AnalizadorLexico lexer = new AnalizadorLexico(sm);
        try {
            boolean huboError = false;
            while (lexer.proximoToken().getTokenType().name() != "EOF") {
                if (lexer.tieneErrores()) huboError = true;
            }
            assertTrue(huboError);
        } finally {
            sm.close();
            Files.deleteIfExists(input);
        }
    }

    private void assertFallaSintactico(String fuente) throws Exception {
        Path input = Files.createTempFile("mini-invalid-sint-", ".java");
        Files.writeString(input, fuente, StandardCharsets.UTF_8);
        SourceManagerImpl sm = new SourceManagerImpl();
        sm.open(input.toString());
        try {
            boolean fallo = false;
            try {
                new Inicial().parse(new AnalizadorLexico(sm));
            } catch (ExcepcionSintactica | ExcepcionLexica exception) {
                fallo = true;
            }
            assertTrue(fallo);
        } finally {
            sm.close();
            Files.deleteIfExists(input);
        }
    }

    private void validarArchivoRecursoInvalido(String ruta) throws Exception {
        Path input = Path.of(ruta);
        SourceManagerImpl sm = new SourceManagerImpl();
        sm.open(input.toString());
        try {
            boolean sintacticoLexicoFallo = false;
            try {
                TablaSimbolos ts = new Inicial().parse(new AnalizadorLexico(sm));
                ts.chequearDeclaraciones();
                if (!ts.getErrores().isEmpty()) return;
            } catch (ExcepcionSintactica | ExcepcionLexica exception) {
                sintacticoLexicoFallo = true;
            }
            assertTrue(ruta + " debería ser inválido", sintacticoLexicoFallo);
        } finally {
            sm.close();
        }
    }
}
