package minijavaCompiler;

import analizadorLexico.AnalizadorLexico;
import analizadorLexico.ExcepcionLexica;
import analizadorSemantico.ExcepcionSemantica;
import analizadorSemantico.TablaSimbolos;
import analizadorSintactico.ExcepcionSintactica;
import analizadorSintactico.Inicial;
import sourcemanager.SourceManagerImpl;
import org.junit.Test;

import java.nio.file.Path;

import static org.junit.Assert.assertTrue;

public class TesterCasosOlvidados {
    @Test
    public void validosQueEstudiantesOlvidan() throws Exception {
        for (String nombre : java.util.Arrays.asList(
                "overlooked-01-ifelse-return.java",
                "overlooked-02-protected-public.java",
                "overlooked-03-static-method.java",
                "overlooked-04-array-index.java",
                "overlooked-05-constructor.java")) {
            assertValidoEsperado("resources/sinErrores/" + nombre);
        }
    }

    @Test
    public void invalidosQueEstudiantesOlvidan() throws Exception {
        for (String nombre : java.util.Arrays.asList(
                "overlooked-error-01-same-local.java",
                "overlooked-error-02-partial-return.java",
                "overlooked-error-03-static-attribute.java",
                "overlooked-error-04-array-index-bool.java",
                "overlooked-error-05-length-assign.java",
                "overlooked-error-06-void-return-value.java",
                "overlooked-error-07-duplicate-method.java")) {
            assertInvalidoEsperado("resources/conErrores/" + nombre);
        }
    }

    private void assertValidoEsperado(String ruta) throws Exception {
        SourceManagerImpl sm = new SourceManagerImpl();
        sm.open(ruta);
        try {
            TablaSimbolos ts = new Inicial().parse(new AnalizadorLexico(sm));
            ts.chequearDeclaraciones();
            assertTrue(ruta + " debería ser válido; errores: " + ts.getErrores(), ts.getErrores().isEmpty());

            traduccion.LayoutMemoria layout = new traduccion.LayoutMemoria();
            layout.calcular(ts);
            String ceiasm = new traduccion.GeneradorCeIVM(ts, layout).generar();
            assertTrue(ruta + " debería generar .CODE", ceiasm.contains(".CODE"));
        } finally {
            sm.close();
        }
    }

    private void assertInvalidoEsperado(String ruta) throws Exception {
        SourceManagerImpl sm = new SourceManagerImpl();
        sm.open(ruta);
        try {
            boolean fallo = false;
            try {
                TablaSimbolos ts = new Inicial().parse(new AnalizadorLexico(sm));
                ts.chequearDeclaraciones();
                fallo = !ts.getErrores().isEmpty();
            } catch (ExcepcionLexica | ExcepcionSintactica exception) {
                fallo = true;
            }
            assertTrue(ruta + " debería ser inválido", fallo);
        } finally {
            sm.close();
        }
    }
}
