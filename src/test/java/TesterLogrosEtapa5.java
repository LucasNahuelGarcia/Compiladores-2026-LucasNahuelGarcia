package minijavaCompiler;

import analizadorLexico.AnalizadorLexico;
import analizadorSemantico.TablaSimbolos;
import analizadorSintactico.Inicial;
import sourcemanager.SourceManagerImpl;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TesterLogrosEtapa5 {
    @Test
    public void postfixLocalIncrementoDecremento() throws Exception {
        validarGeneracion("class Init { static void main() { int i = 5; i++; i--; debugPrint(i); } }");
    }

    @Test
    public void postfixParametro() throws Exception {
        validarGeneracion("class Aa { void f(int x) { x++; debugPrint(x); x--; debugPrint(x); } } class Init { static void main() { var a = new Aa(); a.f(7); } }");
    }

    @Test
    public void postfixAtributo() throws Exception {
        validarGeneracion("class Aa { int x; void f() { x++; debugPrint(x); x--; debugPrint(x); } } class Init { static void main() { var a = new Aa(); a.f(); } }");
    }

    @Test
    public void localClasicaSinInicializacion() throws Exception {
        validarGeneracion("class Init { static void main() { int i; i = 9; debugPrint(i); } }");
    }

    @Test
    public void forClasicoCompleto() throws Exception {
        validarGeneracion("class Init { static void main() { int i; for (i = 1; i <= 3; i++) { debugPrint(i); } } }");
    }

    @Test
    public void atributosInicializadosEnConstructor() throws Exception {
        validarGeneracion("class Aa { int x; int y; } class Init { static void main() { var a = new Aa(); debugPrint(a.x); debugPrint(a.y); } }");
    }

    private void validarGeneracion(String fuente) throws Exception {
        Path input = Files.createTempFile("logro-etapa5-", ".java");
        Path output = Files.createTempFile("logro-etapa5-", ".txt");
        Files.writeString(input, fuente, StandardCharsets.UTF_8);
        SourceManagerImpl sm = new SourceManagerImpl();
        sm.open(input.toString());
        TablaSimbolos ts;
        try {
            ts = new Inicial().parse(new AnalizadorLexico(sm));
            ts.chequearDeclaraciones();
            assertTrue(ts.getErrores().isEmpty());
        } finally {
            sm.close();
        }

        try {
            traduccion.LayoutMemoria layout = new traduccion.LayoutMemoria();
            layout.calcular(ts);
            String ceiasm = new traduccion.GeneradorCeIVM(ts, layout).generar();
            assertTrue(ceiasm.contains(".CODE"));
        } finally {
            Files.deleteIfExists(input);
            Files.deleteIfExists(output);
        }
    }
}
