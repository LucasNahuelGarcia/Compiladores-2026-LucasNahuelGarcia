package minijavaCompiler;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Pruebas de caja negra para el JAR, sus errores y sus artefactos de salida. */
public class TesterRobustezCLI {
    private static final Path COMPILER_JAR = Path.of("build", "libs", "Compilador_2026.jar");

    @Rule
    public final TemporaryFolder temporal = new TemporaryFolder();

    @Test
    public void aceptaElModoSemanticoConUnArgumento() throws Exception {
        Path fuente = escribirFuente("class Init { static void main() { System.printIln(7); } }");

        ResultadoProceso resultado = ejecutar(List.of(fuente.toString()));

        assertFalse(resultado.salida, resultado.excedido);
        assertTrue(resultado.salida, resultado.salida.contains("[SinErrores]"));
        assertFalse(resultado.salida, resultado.salida.contains("Exception in thread"));
    }

    @Test
    public void erroresDeArgumentosYArchivoInexistenteSeInformanSinStackTrace() throws Exception {
        ResultadoProceso sinArgumentos = ejecutar(List.of());
        ResultadoProceso argumentosDeMas = ejecutar(List.of("a.java", "a.ceiasm", "extra"));
        ResultadoProceso archivoInexistente = ejecutar(List.of(
                temporal.getRoot().toPath().resolve("no-existe.java").toString()));

        assertErrorControlado(sinArgumentos, "[Error:archivo|0]");
        assertErrorControlado(argumentosDeMas, "[Error:archivo|0]");
        assertErrorControlado(archivoInexistente, "[Error:archivo|0]");
    }

    @Test
    public void errorAlEscribirEnUnDirectorioInexistenteEsControlado() throws Exception {
        Path fuente = escribirFuente("class Init { static void main() { } }");
        Path salida = temporal.getRoot().toPath().resolve("directorio-ausente/salida.ceiasm");
        ResultadoProceso resultado = ejecutar(List.of(fuente.toString(), salida.toString()));

        assertErrorControlado(resultado, "[Error:archivo|0]");
    }

    @Test
    public void fixturesInvalidosSeRechazanPorElJAR() throws Exception {
        Path directorioErrores = Path.of("resources", "conErrores");
        List<Path> fuentes;
        try (Stream<Path> archivos = Files.list(directorioErrores)) {
            fuentes = archivos.filter(path -> path.toString().endsWith(".java")).sorted().toList();
        }
        assertFalse("No se encontraron fixtures de error", fuentes.isEmpty());

        for (Path fuente : fuentes) {
            Path salida = temporal.getRoot().toPath().resolve(fuente.getFileName() + ".ceiasm");
            ResultadoProceso resultado = ejecutar(List.of(fuente.toAbsolutePath().toString(), salida.toString()));

            assertFalse(fuente + ": el proceso excedió el tiempo límite", resultado.excedido);
            assertFalse(fuente + ": informó éxito ante una entrada inválida\n" + resultado.salida,
                    resultado.salida.contains("[SinErrores]") || resultado.salida.contains("Compilacion exitosa"));
            assertTrue(fuente + ": no mostró diagnóstico\n" + resultado.salida,
                    resultado.salida.contains("[Error:") || resultado.salida.contains("Error Lexico")
                            || resultado.salida.contains("Error Sintactico"));
            assertFalse(fuente + ": imprimió una excepción interna\n" + resultado.salida,
                    resultado.salida.contains("Exception in thread"));
        }
    }

    @Test
    public void entradasLexicasMalformadasSeRechazanSinGenerarCodigo() throws Exception {
        List<String> fuentes = List.of(
                "class Init { static void main() { @ } }",
                "class Init { static void main() { int valor = 1234567890; } }",
                "class Init { static void main() { System.printSln(\"sin cerrar); } }",
                "class Init { static void main() { if (true & false) { } } }",
                "class Init { /* comentario sin cerrar");
        int caso = 0;

        for (String texto : fuentes) {
            Path fuente = escribirFuente(texto);
            Path salida = temporal.getRoot().toPath().resolve("lexico-" + caso++ + ".ceiasm");
            ResultadoProceso resultado = ejecutar(List.of(fuente.toString(), salida.toString()));

            assertFalse(resultado.salida, resultado.excedido);
            assertFalse(resultado.salida, resultado.salida.contains("[SinErrores]"));
            assertTrue(resultado.salida, resultado.salida.contains("Error Lexico"));
            assertFalse(resultado.salida, resultado.salida.contains("Exception in thread"));
        }
    }

    @Test
    public void erroresSintacticosAlFinalYEnMedioDelArchivoSeRechazan() throws Exception {
        List<String> fuentes = List.of(
                "class Init { static void main() { System.printIln(1); }",
                "class Init { static void main() { System.printIln(1) } }",
                "class Init { static void main() { if (true) { } } } inesperado");
        int caso = 0;

        for (String texto : fuentes) {
            Path fuente = escribirFuente(texto);
            Path salida = temporal.getRoot().toPath().resolve("sintaxis-" + caso++ + ".ceiasm");
            ResultadoProceso resultado = ejecutar(List.of(fuente.toString(), salida.toString()));

            assertFalse(resultado.salida, resultado.excedido);
            assertFalse(resultado.salida, resultado.salida.contains("[SinErrores]"));
            assertTrue(resultado.salida, resultado.salida.contains("Error Sintactico"));
            assertFalse(resultado.salida, resultado.salida.contains("Exception in thread"));
        }
    }

    @Test
    public void compilacionesRepetidasGeneranElMismoCeIASM() throws Exception {
        Path fuente = escribirFuente("class Init { static void main() { "
                + "System.printIln((7 * 6) + 1); } }");
        Path primeraSalida = temporal.getRoot().toPath().resolve("primera.ceiasm");
        Path segundaSalida = temporal.getRoot().toPath().resolve("segunda.ceiasm");

        ResultadoProceso primera = ejecutar(List.of(fuente.toString(), primeraSalida.toString()));
        ResultadoProceso segunda = ejecutar(List.of(fuente.toString(), segundaSalida.toString()));

        assertCompilacionExitosa(primera, primeraSalida);
        assertCompilacionExitosa(segunda, segundaSalida);
        assertEquals(Files.readString(primeraSalida, StandardCharsets.UTF_8),
                Files.readString(segundaSalida, StandardCharsets.UTF_8));
    }

    private Path escribirFuente(String texto) throws Exception {
        Path archivo = temporal.newFile("fuente-" + System.nanoTime() + ".java").toPath();
        Files.writeString(archivo, texto, StandardCharsets.UTF_8);
        return archivo;
    }

    private void assertCompilacionExitosa(ResultadoProceso resultado, Path salida) throws Exception {
        assertFalse(resultado.salida, resultado.excedido);
        assertTrue(resultado.salida, resultado.salida.contains("[SinErrores]"));
        assertTrue("No se generó CeIASM", Files.exists(salida) && Files.size(salida) > 0);
    }

    private void assertErrorControlado(ResultadoProceso resultado, String esperado) {
        assertFalse(resultado.salida, resultado.excedido);
        assertTrue(resultado.salida, resultado.salida.contains(esperado));
        assertFalse(resultado.salida, resultado.salida.contains("Exception in thread"));
    }

    private ResultadoProceso ejecutar(List<String> argumentos) throws Exception {
        String binario = System.getProperty("os.name").toLowerCase().contains("win") ? "java.exe" : "java";
        List<String> comando = new ArrayList<>();
        comando.add(Path.of(System.getProperty("java.home"), "bin", binario).toString());
        comando.add("-jar");
        comando.add(COMPILER_JAR.toAbsolutePath().toString());
        comando.addAll(argumentos);

        Path log = temporal.newFile("cli-" + System.nanoTime() + ".log").toPath();
        try {
            Process proceso = new ProcessBuilder(comando)
                    .redirectErrorStream(true)
                    .redirectOutput(log.toFile())
                    .start();
            try (var stdin = proceso.getOutputStream()) {
                // El compilador no consume stdin; cerrar el flujo evita dejar el proceso esperando.
            }
            boolean termino = proceso.waitFor(15, TimeUnit.SECONDS);
            if (!termino) {
                proceso.destroyForcibly();
                proceso.waitFor();
            }
            String salida = Files.readString(log, StandardCharsets.UTF_8);
            return new ResultadoProceso(!termino, salida);
        } finally {
            Files.deleteIfExists(log);
        }
    }

    private static final class ResultadoProceso {
        private final boolean excedido;
        private final String salida;

        private ResultadoProceso(boolean excedido, String salida) {
            this.excedido = excedido;
            this.salida = salida;
        }
    }
}
