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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TesterCasosAfilados {
    private static final Path CEIVM_JAR = Path.of("CeiVM", "CeIVM-cei2011.jar");

    @Test
    public void sharpValidos() throws Exception {
        List<String> fallos = new ArrayList<>();
        for (String nombre : java.util.Arrays.asList(
                "sharp-01-recursion.java",
                "sharp-02-mid-return.java",
                "sharp-03-shadow-scope.java",
                "sharp-04-chain-assignment.java",
                "sharp-05-override.java",
                "sharp-06-postfix-expression.java",
                "sharp-07-deep-for.java")) {
            try {
                assertValido("resources/sinErrores/" + nombre);
            } catch (AssertionError error) {
                fallos.add(nombre + ": " + error.getMessage());
            }
        }
        assertTrue("Fallaron casos válidos al ejecutarse en CeIVM:\n" + String.join("\n", fallos),
                fallos.isEmpty());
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
            ejecutarEnCeIVM(ruta, ceiasm, salidaEsperada(ruta));
        } finally {
            sm.close();
        }
    }

    private String salidaEsperada(String ruta) throws Exception {
        String primeraLinea = Files.readAllLines(Path.of(ruta), StandardCharsets.UTF_8).get(0).trim();
        assertTrue(ruta + " debe declarar una salida esperada en su primera línea",
                primeraLinea.startsWith("///") && primeraLinea.endsWith("&exitosamente"));
        String valores = primeraLinea.substring(3, primeraLinea.length() - "&exitosamente".length());
        return String.join("", valores.split("&", -1));
    }

    private void ejecutarEnCeIVM(String ruta, String codigo, String salidaEsperada) throws Exception {
        Path ceiasm = Files.createTempFile("sharp-e2e-", ".ceiasm");
        Path archivoSalida = Files.createTempFile("sharp-e2e-", ".log");
        try {
            Files.writeString(ceiasm, codigo, StandardCharsets.UTF_8);
            Path java = Path.of(System.getProperty("java.home"), "bin", "java");
            Process proceso = new ProcessBuilder(java.toString(), "-jar",
                    CEIVM_JAR.toAbsolutePath().toString(), ceiasm.toString())
                    .redirectErrorStream(true)
                    .redirectOutput(archivoSalida.toFile())
                    .start();
            if (!proceso.waitFor(10, TimeUnit.SECONDS)) {
                proceso.destroyForcibly();
                throw new AssertionError(ruta + " excedió el límite de 10 segundos en CeIVM");
            }

            String ejecucion = Files.readString(archivoSalida, StandardCharsets.UTF_8);
            String diagnostico = ruta + "\nSalida de CeIVM:\n" + ejecucion + "\nCeIASM:\n" + codigo;
            assertEquals(diagnostico, 0, proceso.exitValue());
            assertFalse(diagnostico, ejecucion.contains("Error en tiempo de ejecución"));
            String finEjecucion = "La ejecución del programa finalizó exitosamente.";
            int fin = ejecucion.lastIndexOf(finEjecucion);
            assertTrue(diagnostico, fin >= 0);
            String separador = "------------------------------------------------------------------";
            int inicioBanner = ejecucion.indexOf(separador);
            int finBanner = ejecucion.indexOf(separador, inicioBanner + separador.length());
            assertTrue(diagnostico, inicioBanner >= 0 && finBanner >= 0);
            String salida = ejecucion.substring(finBanner + separador.length(), fin).trim();
            assertEquals(diagnostico, salidaEsperada, salida);
        } finally {
            Files.deleteIfExists(ceiasm);
            Files.deleteIfExists(archivoSalida);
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
