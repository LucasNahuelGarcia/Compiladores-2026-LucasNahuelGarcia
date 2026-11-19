package minijavaCompiler;

import analizadorLexico.AnalizadorLexico;
import analizadorLexico.ExcepcionLexica;
import analizadorSemantico.TablaSimbolos;
import analizadorSintactico.ExcepcionSintactica;
import analizadorSintactico.Inicial;
import sourcemanager.SourceManagerImpl;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TesterCasosAfilados {
    @Test
    public void sharpValidos() throws Exception {
        for (String nombre : java.util.Arrays.asList(
                "sharp-01-recursion.java",
                "sharp-02-mid-return.java",
                "sharp-03-shadow-scope.java",
                "sharp-04-chain-assignment.java",
                "sharp-05-override.java",
                "sharp-06-postfix-expression.java",
                "sharp-07-deep-for.java")) {
            assertValido("resources/sinErrores/" + nombre);
        }
    }

    @Test
    public void sharpInvalidos() throws Exception {
        for (String nombre : java.util.Arrays.asList(
                "sharp-error-01-missing-return.java",
                "sharp-error-02-duplicate-local.java",
                "sharp-error-03-var-if-direct.java",
                "sharp-error-04-private-parent-attribute.java",
                "sharp-error-05-static-instance-call.java",
                "sharp-error-06-no-init.java")) {
            assertInvalido("resources/conErrores/" + nombre);
        }
    }

    private void assertValido(String ruta) throws Exception {
        Path input = Path.of(ruta);
        SourceManagerImpl sm = new SourceManagerImpl();
        sm.open(input.toString());
        try {
            TablaSimbolos ts = new Inicial().parse(new AnalizadorLexico(sm));
            ts.chequearDeclaraciones();
            assertTrue(ruta + " debería ser válido; errores: " + ts.getErrores(), ts.getErrores().isEmpty());
            traduccion.LayoutMemoria layout = new traduccion.LayoutMemoria();
            layout.calcular(ts);
            String ceiasm = new traduccion.GeneradorCeIVM(ts, layout).generar();
            assertFalse(ruta + " no produjo código", ceiasm.isBlank());
            assertTrue(ruta + " debe contener .CODE", ceiasm.contains(".CODE"));
        } finally {
            sm.close();
        }
    }

    private void assertInvalido(String ruta) throws Exception {
        Path input = Path.of(ruta);
        SourceManagerImpl sm = new SourceManagerImpl();
        sm.open(input.toString());
        try {
            boolean fallo = false;
            try {
                TablaSimbolos ts = new Inicial().parse(new AnalizadorLexico(sm));
                ts.chequearDeclaraciones();
                fallo = !ts.getErrores().isEmpty();
            } catch (ExcepcionLexica | ExcepcionSintactica exception) {
                fallo = true;
            }
            if (!fallo && ruta.endsWith("sharp-error-06-no-init.java")) {
                SourceManagerImpl smGeneracion = new SourceManagerImpl();
                smGeneracion.open(ruta);
                try {
                    TablaSimbolos ts = new Inicial().parse(new AnalizadorLexico(smGeneracion));
                    ts.chequearDeclaraciones();
                    traduccion.LayoutMemoria layout = new traduccion.LayoutMemoria();
                    layout.calcular(ts);
                    try {
                        new traduccion.GeneradorCeIVM(ts, layout).generar();
                    } catch (analizadorSemantico.ExcepcionSemantica exception) {
                        fallo = true;
                    }
                } finally {
                    smGeneracion.close();
                }
            }
            assertTrue(ruta + " debería ser inválido", fallo);
        } finally {
            sm.close();
        }
    }
}
