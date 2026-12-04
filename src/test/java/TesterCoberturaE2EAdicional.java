package minijavaCompiler;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** Pruebas de caja negra del JAR y de las instrucciones CeIASM que genera. */
public class TesterCoberturaE2EAdicional {
    private static final Path COMPILER_JAR = Path.of("build", "libs", "Compilador_2026.jar");
    private static final Pattern ETIQUETA = Pattern.compile("(?m)^([A-Za-z_][A-Za-z0-9_]*):$");
    private static final Pattern SALTO = Pattern.compile(
            "(?m)^\\s*(?:JUMP|BF|BT)\\s+([A-Za-z_][A-Za-z0-9_]*)\\s*$");

    @Rule
    public final TemporaryFolder temporal = new TemporaryFolder();

    @Test
    public void expresionAnidadaGeneraTodosLosOperandosYOperadores() throws Exception {
        String expresion = "1";
        for (int i = 0; i < 64; i++) expresion = "1 + (" + expresion + ")";

        String codigo = compilar("class Init { static void main() { System.printIln("
                + expresion + "); } }");

        assertEquals(65, contarInstruccion(codigo, "PUSH 1"));
        assertEquals(64, contarInstruccion(codigo, "ADD"));
    }

    @Test
    public void retornosEnCiclosAnidadosGeneranSaltosConDestinoDefinido() throws Exception {
        String fuente = "class Init { "
                + "static int buscar() { int i = 0; int j = 0; "
                + "while (i < 5) { for (j = 0; j < 10; j++) { "
                + "if (i == 2) { if (j == 3) return i * 10 + j; } } i++; } "
                + "return -1; } "
                + "static void main() { System.printIln(buscar()); } }";
        String codigo = compilar(fuente);

        assertTrue(codigo, codigo.matches("(?s).*\\bwhile[0-9]+:.*"));
        assertTrue(codigo, codigo.matches("(?s).*\\bfor[0-9]+:.*"));
        assertTrue(codigo, codigo.matches("(?s).*JUMP return[0-9]+.*"));
        assertSaltosResueltos(codigo);
    }

    @Test
    public void llamadaRecursivaGeneraLaEtiquetaYLaInvocacionDelMetodo() throws Exception {
        String fuente = "class Init { "
                + "static int suma(int n) { if (n == 0) return 0; return n + suma(n - 1); } "
                + "static void main() { System.printIln(suma(50)); } }";
        String codigo = compilar(fuente);

        assertTrue(codigo, codigo.contains("lm_Init_suma_int:"));
        assertTrue(codigo, codigo.contains("PUSH lm_Init_suma_int\nCALL"));
        assertTrue(codigo, codigo.matches("(?s).*JUMP return[0-9]+.*"));
    }

    @Test
    public void debugPrintDeUsuarioSeCompilaComoLlamadaYSeConservaElBuiltin() throws Exception {
        String fuente = "class Aa { static int debugPrint(int x, int y) { return x + y; } } "
                + "class Init { static void main() { "
                + "System.printIln(Aa.debugPrint(3, 4)); debugPrint(9); } }";
        String codigo = compilar(fuente);

        assertTrue(codigo, codigo.contains("lm_Aa_debugPrint_int_int:"));
        assertTrue(codigo, codigo.contains("PUSH lm_Aa_debugPrint_int_int\nCALL"));
        assertEquals(1, contarInstruccion(codigo, "CALL"));
        assertEquals(2, contarInstruccion(codigo, "IPRINT"));
    }

    @Test
    public void firmasConSeparadoresAmbiguosGeneranEtiquetasDistintas() throws Exception {
        String fuente = "class Caja<T> {} class TipoAa {} "
                + "class Cc { int f(Caja<TipoAa> x) { return 1; } "
                + "int f(Caja x, TipoAa y) { return 2; } } "
                + "class Init { static void main() { } }";
        String codigo = compilar(fuente);
        Set<String> etiquetas = new HashSet<>();
        Matcher encontradas = ETIQUETA.matcher(codigo);
        while (encontradas.find()) {
            if (encontradas.group(1).startsWith("lm_Cc_f_"))
                etiquetas.add(encontradas.group(1));
        }
        String vt = codigo.lines()
                .filter(linea -> linea.startsWith("VT_Cc: DW"))
                .findFirst().orElse("");

        assertEquals("Cada overload debe tener una etiqueta única", 2, etiquetas.size());
        assertTrue("Falta la tabla virtual de Cc", !vt.isEmpty());
        for (String etiqueta : etiquetas)
            assertTrue("La VT debe apuntar a " + etiqueta, vt.contains(etiqueta));
    }

    @Test
    public void escapeCharArbitrarioSeTraduceOSeRechazaControladamente() throws Exception {
        ResultadoCompilacion resultado = intentarCompilar(
                "class Init { static void main() { System.printCln('\\q'); } }");

        assertFalse(resultado.diagnostico,
                resultado.diagnostico.contains("Exception in thread"));
        if (resultado.tuvoExito()) {
            assertNotNull("El compilador informó éxito sin generar CeIASM", resultado.codigo);
            assertTrue(resultado.codigo, resultado.codigo.contains("\nPUSH 113\n"));
            assertTrue(resultado.codigo, resultado.codigo.contains("\nCPRINT\n"));
        } else {
            assertRechazoControlado(resultado);
        }
    }

    @Test
    public void incrementoYDecrementoDeIndiceSeGeneranOSeRechazan() throws Exception {
        String fuente = "class Operador { void cambiar(int[] valores, int indice) { "
                + "valores[indice]++; valores[indice]--; } } "
                + "class Init { static void main() { } }";
        ResultadoCompilacion resultado = intentarCompilar(fuente);

        assertFalse(resultado.diagnostico,
                resultado.diagnostico.contains("Exception in thread"));
        if (resultado.tuvoExito()) {
            assertNotNull("El compilador informó éxito sin generar CeIASM", resultado.codigo);
            String cuerpo = cuerpoMetodo(resultado.codigo,
                    "lm_Operador_cambiar_int_int");
            assertEquals("Cada postfijo debe leer el elemento", 2,
                    contarInstruccionEnTexto(cuerpo, "LOADREF 0"));
            assertEquals("Cada postfijo debe escribir el elemento", 2,
                    contarInstruccionEnTexto(cuerpo, "STOREREF 0"));
        } else {
            assertRechazoControlado(resultado);
        }
    }

    @Test
    public void incrementoYDecrementoDeCampoEncadenadoUsanElReceptorOSeRechazan()
            throws Exception {
        String fuente = "class Caja { int valor; } "
                + "class Operador { void cambiar(Caja caja) { "
                + "caja.valor++; caja.valor--; } } "
                + "class Init { static void main() { } }";
        ResultadoCompilacion resultado = intentarCompilar(fuente);

        assertFalse(resultado.diagnostico,
                resultado.diagnostico.contains("Exception in thread"));
        if (resultado.tuvoExito()) {
            assertNotNull("El compilador informó éxito sin generar CeIASM", resultado.codigo);
            String cuerpo = cuerpoMetodo(resultado.codigo,
                    "lm_Operador_cambiar_Caja");
            assertEquals("Cada postfijo debe evaluar el parámetro receptor", 2,
                    contarInstruccionEnTexto(cuerpo, "LOAD 4"));
            assertEquals("Cada postfijo debe escribir el campo del receptor", 2,
                    contarInstruccionEnTexto(cuerpo, "STOREREF 1"));
        } else {
            assertRechazoControlado(resultado);
        }
    }

    @Test
    public void literalesEnterosLimiteGeneranOperacionesAritmeticasCorrectas() throws Exception {
        String fuente = "class Init { static void main() { "
                + "int maximo = 999999999 + 999999999 + 147483649; "
                + "int minimo = 0 - 999999999 - 999999999 - 147483650; "
                + "System.printIln(maximo); System.printIln(minimo); } }";
        String codigo = compilar(fuente);

        assertEquals(4, contarInstruccion(codigo, "PUSH 999999999"));
        assertEquals(1, contarInstruccion(codigo, "PUSH 147483649"));
        assertEquals(1, contarInstruccion(codigo, "PUSH 147483650"));
        assertEquals(2, contarInstruccion(codigo, "ADD"));
        assertEquals(3, contarInstruccion(codigo, "SUB"));
    }

    @Test
    public void lecturaYEscrituraGeneranLasInstruccionesDeEntradaYSalida() throws Exception {
        String fuente = "class Init { static void main() { "
                + "int digito = System.read() - 48; "
                + "System.printIln(digito); System.printIln(digito * 10); } }";
        String codigo = compilar(fuente);

        assertEquals(1, contarInstruccion(codigo, "READ"));
        assertEquals(1, contarInstruccion(codigo, "PUSH 48"));
        assertEquals(1, contarInstruccion(codigo, "SUB"));
        assertEquals(2, contarInstruccion(codigo, "IPRINT"));
        assertEquals(2, contarInstruccion(codigo, "PRNLN"));
    }

    @Test
    public void arreglosGeneranReservaLongitudIndexacionYAcceso() throws Exception {
        String fuente = "class Init { static void main() { int[] valores = new int[0]; "
                + "valores[0] = 9; System.printIln(valores[0]); "
                + "System.printIln(valores.length); } }";
        String codigo = compilar(fuente);

        assertTrue(codigo, codigo.contains("array_length"));
        assertTrue(codigo, codigo.contains("PUSH simple_malloc"));
        assertTrue(codigo, codigo.contains("LOADREF 0"));
        assertTrue(codigo, codigo.contains("STOREREF 0"));
        assertTrue(codigo, contarInstruccion(codigo, "ADD") >= 3);
    }

    @Test
    public void expresionesGeneradasConSemillaFijaCubrenOperadoresAritmeticos() throws Exception {
        Random random = new Random(20261204L);
        StringBuilder fuente = new StringBuilder("class Init { static void main() { ");
        Map<String, Integer> esperadas = new HashMap<>();
        String[] operadores = {"+", "-", "*"};
        Map<String, String> instrucciones = Map.of("+", "ADD", "-", "SUB", "*", "MUL");

        for (int caso = 0; caso < 20; caso++) {
            String expresion = Integer.toString(random.nextInt(11) - 5);
            for (int paso = 0; paso < 6; paso++) {
                String operador = operadores[random.nextInt(operadores.length)];
                int operando = random.nextInt(7) - 3;
                expresion = "(" + expresion + " " + operador + " " + operando + ")";
                esperadas.merge(instrucciones.get(operador), 1, Integer::sum);
            }
            fuente.append("System.printIln(").append(expresion).append("); ");
        }
        fuente.append("} }");
        String codigo = compilar(fuente.toString());

        for (Map.Entry<String, Integer> entrada : esperadas.entrySet())
            assertEquals(entrada.getKey(), (int) entrada.getValue(), contarInstruccion(codigo, entrada.getKey()));
    }

    @Test
    public void formatoDeSaltosDeLineaYComentariosNoCambianElCeIASM() throws Exception {
        String fuente = "class Init {\n"
                + "  static void main() {\n"
                + "    int total = 0;\n"
                + "    int i = 1;\n"
                + "    for (i = 1; i <= 4; i++) { total = total + i; }\n"
                + "    System.printIln(total);\n"
                + "  }\n"
                + "}";
        String base = compilar(fuente);
        String crlf = compilar(fuente.replace("\n", "\r\n"));
        String comentada = compilar("/* comentario inicial */\n"
                + fuente.replace("int total = 0;", "int total = 0; // comentario de línea\n"));

        assertEquals(base, crlf);
        assertEquals(base, comentada);
    }

    @Test
    public void divisionIndexacionYAccesoAMiembroGeneranCeIASM() throws Exception {
        String division = compilar("class Init { static void main() { System.printIln(5 / 0); } }");
        String arreglo = compilar("class Init { static void main() { int[] valores = new int[1]; "
                + "System.printIln(valores[1]); } }");
        String miembro = compilar("class Caja { int valor; } class Init { "
                + "static Caja vacia() { return null; } "
                + "static void main() { var caja = vacia(); System.printIln(caja.valor); } }");

        assertEquals(1, contarInstruccion(division, "DIV"));
        assertTrue(arreglo, arreglo.contains("LOADREF 0"));
        assertTrue(arreglo, contarInstruccion(arreglo, "ADD") >= 2);
        assertTrue(miembro, miembro.contains("LOADREF 1"));
        assertTrue(miembro, miembro.contains("CALL"));
    }

    private String compilar(String fuente) throws Exception {
        Path directorio = temporal.newFolder().toPath();
        Path archivoFuente = directorio.resolve("programa.java");
        Path ceiasm = directorio.resolve("programa.ceiasm");
        Path salida = temporal.newFile("compilador-" + System.nanoTime() + ".log").toPath();
        Files.writeString(archivoFuente, fuente, StandardCharsets.UTF_8);
        String binario = System.getProperty("os.name").toLowerCase().contains("win") ? "java.exe" : "java";
        List<String> comando = List.of(Path.of(System.getProperty("java.home"), "bin", binario).toString(),
                "-jar", COMPILER_JAR.toAbsolutePath().toString(), archivoFuente.toString(), ceiasm.toString());

        try {
            Process proceso = new ProcessBuilder(comando)
                    .redirectErrorStream(true)
                    .redirectOutput(salida.toFile())
                    .start();
            try (var stdin = proceso.getOutputStream()) {
                // El compilador no lee entrada estándar.
            }
            boolean termino = proceso.waitFor(15, TimeUnit.SECONDS);
            if (!termino) {
                proceso.destroyForcibly();
                proceso.waitFor();
            }
            String diagnostico = Files.readString(salida, StandardCharsets.UTF_8);
            assertTrue("El compilador excedió el tiempo límite: " + diagnostico, termino);
            assertTrue(diagnostico, diagnostico.contains("[SinErrores]"));
            assertTrue("No se generó CeIASM: " + diagnostico,
                    Files.exists(ceiasm) && Files.size(ceiasm) > 0);
            String codigo = Files.readString(ceiasm, StandardCharsets.UTF_8);
            assertTrue(codigo, codigo.contains(".CODE"));
            return codigo;
        } finally {
            Files.deleteIfExists(salida);
        }
    }

    private ResultadoCompilacion intentarCompilar(String fuente) throws Exception {
        Path directorio = temporal.newFolder().toPath();
        Path archivoFuente = directorio.resolve("programa.java");
        Path ceiasm = directorio.resolve("programa.ceiasm");
        Path salida = temporal.newFile("compilador-resultado-" + System.nanoTime() + ".log").toPath();
        Files.writeString(archivoFuente, fuente, StandardCharsets.UTF_8);
        String binario = System.getProperty("os.name").toLowerCase().contains("win") ? "java.exe" : "java";
        List<String> comando = List.of(Path.of(System.getProperty("java.home"), "bin", binario).toString(),
                "-jar", COMPILER_JAR.toAbsolutePath().toString(), archivoFuente.toString(), ceiasm.toString());

        try {
            Process proceso = new ProcessBuilder(comando)
                    .redirectErrorStream(true)
                    .redirectOutput(salida.toFile())
                    .start();
            try (var stdin = proceso.getOutputStream()) {
                // El compilador no consume entrada estándar.
            }
            boolean termino = proceso.waitFor(15, TimeUnit.SECONDS);
            if (!termino) {
                proceso.destroyForcibly();
                proceso.waitFor();
            }
            String diagnostico = Files.readString(salida, StandardCharsets.UTF_8);
            assertTrue("El compilador excedió el tiempo límite: " + diagnostico, termino);
            String codigo = Files.exists(ceiasm)
                    ? Files.readString(ceiasm, StandardCharsets.UTF_8) : null;
            return new ResultadoCompilacion(diagnostico, codigo);
        } finally {
            Files.deleteIfExists(salida);
        }
    }

    private void assertRechazoControlado(ResultadoCompilacion resultado) {
        assertFalse(resultado.diagnostico,
                resultado.diagnostico.contains("Exception in thread"));
        assertTrue("Debe informar un error controlado: " + resultado.diagnostico,
                resultado.diagnostico.contains("[Error:")
                        || resultado.diagnostico.contains("Error Lexico")
                        || resultado.diagnostico.contains("Error Sintactico"));
        assertFalse("No debe declarar éxito al rechazar la entrada",
                resultado.tuvoExito());
    }

    private String cuerpoMetodo(String codigo, String etiqueta) {
        int inicio = codigo.indexOf(etiqueta + ":\n");
        assertTrue("No se generó el método " + etiqueta, inicio >= 0);
        int fin = codigo.indexOf("\nreturn", inicio);
        assertTrue("No se encontró el epílogo del método " + etiqueta, fin > inicio);
        return codigo.substring(inicio, fin);
    }

    private int contarInstruccionEnTexto(String codigo, String instruccion) {
        return (int) codigo.lines().map(String::trim).filter(instruccion::equals).count();
    }

    private int contarInstruccion(String codigo, String instruccion) {
        boolean enCodigo = false;
        int cantidad = 0;
        for (String linea : codigoEntradaPrincipal(codigo).split("\\R")) {
            String limpia = linea.trim();
            if (limpia.equals(".CODE")) {
                enCodigo = true;
                continue;
            }
            if (limpia.equals(".DATA")) enCodigo = false;
            if (enCodigo && limpia.equals(instruccion)) cantidad++;
        }
        return cantidad;
    }

    private String codigoEntradaPrincipal(String codigo) {
        int inicio = codigo.indexOf(".CODE\nlm_main:\n");
        assertTrue(codigo, inicio >= 0);
        int fin = codigo.indexOf("\nHALT\n", inicio);
        assertTrue(codigo, fin >= 0);
        return codigo.substring(inicio, fin + "\nHALT".length());
    }

    private void assertSaltosResueltos(String codigo) {
        Set<String> etiquetas = new HashSet<>();
        Matcher etiquetasEncontradas = ETIQUETA.matcher(codigo);
        while (etiquetasEncontradas.find()) etiquetas.add(etiquetasEncontradas.group(1));

        Matcher saltosEncontrados = SALTO.matcher(codigo);
        while (saltosEncontrados.find())
            assertTrue("Falta la etiqueta destino " + saltosEncontrados.group(1),
                    etiquetas.contains(saltosEncontrados.group(1)));
    }

    private static final class ResultadoCompilacion {
        private final String diagnostico;
        private final String codigo;

        private ResultadoCompilacion(String diagnostico, String codigo) {
            this.diagnostico = diagnostico;
            this.codigo = codigo;
        }

        private boolean tuvoExito() {
            return diagnostico.contains("[SinErrores]");
        }
    }
}
