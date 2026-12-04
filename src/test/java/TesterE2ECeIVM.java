package minijavaCompiler;

import org.junit.Test;
import traduccion.Traductor;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class TesterE2ECeIVM {
    private static final Path CEIVM_JAR = Path.of("CeiVM", "CeIVM-cei2011.jar");

    @Test
    public void llamadaEstaticaRetornaResultado() throws Exception {
        String codigo = traducir("class Calculadora { static int sumar(int a, int b) { return a + b; } } "
                + "class Init { static void main() { debugPrint(Calculadora.sumar(4, 5)); } }");
        assertTrue("El método debe emitir su epílogo común:\n" + codigo, codigo.contains("return"));
        ejecutar(codigo, "9");
    }

    @Test
    public void whileIfElseYOperacionesAritmeticas() throws Exception {
        assertEjecuta("class Init { static void main() { int i = 0; int total = 0; "
                + "while (i < 4) { total = total + i; i++; } "
                + "if (total == 6) { debugPrint(total); } else { debugPrint(-1); } } }", "6");
    }

    @Test
    public void returnDentroDeIfDetieneLaEjecucion() throws Exception {
        assertEjecuta("class Init { static void main() { "
                + "if (true) { return; } debugPrint(2); } }", new String[0]);
    }

    @Test
    public void returnDentroDeIfEnMetodo() throws Exception {
        assertEjecuta("class Caja { int calcular() { if (true) { return 7; } return 2; } } "
                + "class Init { static void main() { var caja = new Caja(); "
                + "debugPrint(caja.calcular()); } }", "7");
    }

    @Test
    public void literalStringEnMain() throws Exception {
        assertEjecuta("class Init { static void main() { System.printSln(\"E2E_STRING_OK\"); } }",
                "E2E_STRING_OK");
    }

    @Test
    public void literalStringDentroDeBloqueAnidado() throws Exception {
        assertEjecuta("class Init { static void main() { if (true) { "
                + "System.printSln(\"E2E_NESTED_OK\"); } } }", "E2E_NESTED_OK");
    }

    @Test
    public void arregloCrearIndexarYConsultarLongitud() throws Exception {
        assertEjecuta("class Init { static void main() { int[] valores = new int[2]; "
                + "valores[0] = 7; System.printIln(valores[0]); System.printIln(valores.length); } }",
                "7", "2");
    }

    @Test
    public void sobrecargaConIgualAridad() throws Exception {
        assertEjecuta("class Selector { static int elegir(int valor) { return 1; } "
                + "static int elegir(boolean valor) { return 2; } } "
                + "class Init { static void main() { debugPrint(Selector.elegir(true)); } }", "2");
    }

    @Test
    public void constructoresYMetodosSobrecargadosSobreCampos() throws Exception {
        assertEjecuta("class Acumulador { int valor; "
                + "Acumulador(int inicial) { valor = inicial; } "
                + "Acumulador(boolean inicial) { if (inicial) valor = 8; else valor = 3; } "
                + "int sumar(int extra) { return valor + extra; } "
                + "int sumar(boolean duplicar) { if (duplicar) return valor + valor; return valor; } } "
                + "class Init { static void main() { var primero = new Acumulador(5); "
                + "var segundo = new Acumulador(true); "
                + "System.printIln(primero.sumar(4)); System.printIln(segundo.sumar(false)); "
                + "System.printIln(segundo.sumar(true)); } }", "9", "8", "16");
    }

    @Test
    public void arregloRecorridoConForYOperaciones() throws Exception {
        assertEjecuta("class Init { static void main() { int[] valores = new int[3]; int i = 0; "
                + "for (i = 0; i < valores.length; i++) { valores[i] = i * 2; } "
            + "System.printIln(valores[0]); System.printIln(valores[1]); "
            + "System.printIln(valores[2]); System.printIln(valores.length); } }", "0", "2", "4", "3");
    }

    @Test
    public void stringEnMetodoDeInstanciaInvocadoDesdeMain() throws Exception {
        assertEjecuta("class Mensajero { void saludar() { System.printSln(\"E2E_METHOD_STRING\"); } } "
                + "class Init { static void main() { var mensajero = new Mensajero(); "
                + "mensajero.saludar(); } }", "E2E_METHOD_STRING");
    }

    @Test
    public void constructorConParametro() throws Exception {
        String codigo = traducir("class Caja { int valor; Caja(int inicial) { valor = inicial; } "
                + "} class Init { static void main() { var caja = new Caja(7); "
                + "debugPrint(caja.valor); } }");
        assertTrue("new debe invocar el constructor con su argumento:\n" + codigo,
                codigo.contains("PUSH lm_Caja_Caja_int\nCALL"));
        ejecutar(codigo, "7");
    }

    @Test
    public void constructorSinParametros() throws Exception {
        assertEjecuta("class Caja { Caja() { } } "
                + "class Init { static void main() { var caja = new Caja(); debugPrint(1); } }", "1");
    }

    @Test
    public void llamadaMetodoInstanciaConRetorno() throws Exception {
        assertEjecuta("class Caja { int sumar(int valor) { return valor + 2; } } "
                + "class Init { static void main() { var caja = new Caja(); "
                + "debugPrint(caja.sumar(5)); } }", "7");
    }

    @Test
    public void llamadaMetodoInstanciaVoid() throws Exception {
        assertEjecuta("class Caja { void mostrar() { debugPrint(5); } } "
                + "class Init { static void main() { var caja = new Caja(); caja.mostrar(); } }", "5");
    }

    @Test
    public void operadorAndEnCeIVM() throws Exception {
        assertEjecuta("class Init { static void main() { "
                + "if (false && true) { debugPrint(1); } else { debugPrint(2); } } }", "2");
    }

    @Test
    public void operadorOrEnCeIVM() throws Exception {
        assertEjecuta("class Init { static void main() { "
                + "if (false || true) { debugPrint(1); } else { debugPrint(2); } } }", "1");
    }

    @Test
    public void andCortocircuitaOperandoDerecho() throws Exception {
        assertEjecuta("class Init { static boolean marcar() { debugPrint(9); return true; } "
                + "static void main() { if (false && marcar()) { debugPrint(1); } "
                + "else { debugPrint(2); } } }", "2");
    }

    @Test
    public void orCortocircuitaOperandoDerecho() throws Exception {
        assertEjecuta("class Init { static boolean marcar() { debugPrint(9); return false; } "
                + "static void main() { if (true || marcar()) { debugPrint(1); } "
                + "else { debugPrint(2); } } }", "1");
    }

    @Test
    public void literalCharSeImprime() throws Exception {
        assertEjecuta("class Init { static void main() { System.printCln('A'); } }", "A");
    }

    @Test
    public void debugPrintRespetaTipoChar() throws Exception {
        assertEjecuta("class Init { static void main() { debugPrint('A'); } }", "A");
    }

    @Test
    public void debugPrintRespetaTipoBoolean() throws Exception {
        assertEjecuta("class Init { static void main() { debugPrint(true); } }", "true");
    }

    @Test
    public void debugPrintRespetaTipoString() throws Exception {
        assertEjecuta("class Init { static void main() { debugPrint(\"E2E_DEBUG_STRING\"); } }",
                "E2E_DEBUG_STRING");
    }

    @Test
    public void literalNullEnComparacion() throws Exception {
        assertEjecuta("class Caja { } class Init { static void main() { var valor = new Caja(); "
                + "if (valor == null) { debugPrint(0); } else { debugPrint(1); } } }", "1");
    }

    @Test
    public void recursoGen04SeEjecutaConHerenciaYStrings() throws Exception {
        String fuente = Files.readString(
                Path.of("resources", "sinErrores", "gen-04.java"), StandardCharsets.UTF_8);
        assertEjecuta(fuente, "12342468hola", "400055");
    }

    @Test
    public void instanciasPadreEHijaAislanCamposYAccedenACamposHeredados() throws Exception {
        String fuente = """
                class Padre { int a; int b; int c; }
                class Hijo extends Padre { int d; int e; }
                class Init {
                    static void main() {
                        var padre = new Padre();
                        var hijo = new Hijo();
                        padre.c = 30;
                        System.printIln(hijo.d);
                        padre.a = 10;
                        padre.b = 20;
                        hijo.a = 11;
                        hijo.b = 21;
                        hijo.c = 31;
                        hijo.d = 41;
                        hijo.e = 51;
                        System.printIln(padre.a);
                        System.printIln(padre.b);
                        System.printIln(padre.c);
                        System.printIln(hijo.a);
                        System.printIln(hijo.b);
                        System.printIln(hijo.c);
                        System.printIln(hijo.d);
                        System.printIln(hijo.e);
                    }
                }
                """;
        assertEjecuta(fuente, "0", "10", "20", "30", "11", "21", "31", "41", "51");
    }

    @Test
    public void sistemaEjecutaFixtureMiniJavaContraSalidaEsperada() throws Exception {
        assertEjecutaFixture("system-test-inheritance");
    }

    @Test
    public void sistemaEjecutaControlDeFlujoYOperacionesAritmeticas() throws Exception {
        assertEjecutaFixture("system-test-control-flow");
    }

    @Test
    public void sistemaEjecutaTodosLosOperadoresSoportados() throws Exception {
        assertEjecutaFixture("system-test-operators");
    }

    @Test
    public void sistemaEjecutaArreglosDeTiposYLongitudesVariadas() throws Exception {
        assertEjecutaFixture("system-test-array-types");
    }

    @Test
    public void sistemaEjecutaForEachSobreArreglos() throws Exception {
        assertEjecutaFixture("system-test-foreach");
    }

    @Test
    public void asignacionEncadenadaConservaElValorEnAmbosDestinos() throws Exception {
        String fuente = Files.readString(
                Path.of("resources", "sinErrores", "sharp-04-chain-assignment.java"),
                StandardCharsets.UTF_8);
        assertEjecuta(fuente, "77");
    }

    @Test
    public void recursoMetodoEstaticoImprimeElResultadoEsperado() throws Exception {
        String fuente = Files.readString(
                Path.of("resources", "sinErrores", "overlooked-03-static-method.java"),
                StandardCharsets.UTF_8);
        assertEjecuta(fuente, "18");
    }

    @Test
    public void llamadasEvalúanReceptorYArgumentosEnOrdenDeIzquierdaADerecha() throws Exception {
        assertEjecuta("class Orden { int estado; "
                + "Orden receptor() { estado = estado * 10 + 1; return this; } "
                + "int marcar(int digito) { estado = estado * 10 + digito; return digito; } "
                + "int observar(int primero, int segundo) { return estado; } } "
                + "class Init { static void main() { var orden = new Orden(); "
                + "System.printIln(orden.receptor().observar(orden.marcar(2), orden.marcar(3))); "
                + "System.printIln(orden.estado); } }", "123", "123");
    }

    @Test
    public void asignacionAIndiceEvalúaDestinoAntesQueElValor() throws Exception {
        assertEjecuta("class Destino { int estado; int[] valores; "
                + "int indice() { estado = estado * 10 + 1; return 0; } "
                + "int valor() { estado = estado * 10 + 2; return estado; } } "
                + "class Init { static void main() { var destino = new Destino(); "
                + "destino.valores = new int[1]; "
                + "destino.valores[destino.indice()] = destino.valor(); "
                + "System.printIln(destino.estado); System.printIln(destino.valores[0]); } }",
                "12", "12");
    }

    @Test
    public void asignacionACampoEvalúaElReceptorAntesQueElValor() throws Exception {
        assertEjecuta("class CajaDestino { int valor; } "
                + "class Operacion { int estado; CajaDestino destino; "
                + "CajaDestino receptor() { estado = estado * 10 + 1; return destino; } "
                + "int valor() { estado = estado * 10 + 2; return estado; } } "
                + "class Init { static void main() { var operacion = new Operacion(); "
                + "operacion.destino = new CajaDestino(); "
                + "operacion.receptor().valor = operacion.valor(); "
                + "System.printIln(operacion.estado); System.printIln(operacion.destino.valor); } }",
                "12", "12");
    }

    @Test
    public void argumentosDeConstructorSeEvalúanEnOrdenYConservanElObjetoAsignado() throws Exception {
        assertEjecuta("class CajaOrden { int primero; int segundo; "
                + "CajaOrden(int primero, int segundo) { this.primero = primero; this.segundo = segundo; } } "
                + "class Fuente { int estado; int siguiente(int digito) { "
                + "estado = estado * 10 + digito; return digito; } } "
                + "class Init { static void main() { var fuente = new Fuente(); "
                + "var caja = new CajaOrden(fuente.siguiente(1), fuente.siguiente(2)); "
                + "System.printIln(caja.primero); System.printIln(caja.segundo); "
                + "System.printIln(fuente.estado); } }", "1", "2", "12");
    }

    @Test
    public void constructorConArgumentoQueAlocaNoPierdeElReceptor() throws Exception {
        assertEjecuta("class Interior { int valor; Interior() { valor = 23; } } "
                + "class Exterior { Interior interior; Exterior(Interior interior) { "
                + "this.interior = interior; } } "
                + "class Init { static void main() { var exterior = new Exterior(new Interior()); "
                + "System.printIln(exterior.interior.valor); } }", "23");
    }

    @Test
    public void incrementoEnSentenciaNoAcumulaValoresEnLaPila() throws Exception {
        assertEjecuta("class Init { static void main() { int i = 0; "
                + "while (i < 20000) { i++; } System.printIln(i); } }", "20000");
    }

    @Test
    public void literalStringDecodificaEscapesComunes() throws Exception {
        String fuente = "class Init { static void main() { "
                + "System.printSln(\"A\\nB\\\\C\\tD\\\"E\"); } }";
        assertEjecuta(fuente, "A", "B\\C\tD\"E");
    }

    @Test
    public void sistemaEjecutaEcuacionesConTresEntradasReales() throws Exception {
        String fuente = Files.readString(
                Path.of("resources", "sinErrores", "system-test-extreme-arithmetic.java"),
                StandardCharsets.UTF_8);
        String codigo = traducir(fuente);

        ejecutarConEntrada(codigo, "2\n", "18", "42", "3", "7", "6", "1", "27", "1",
                "2", "2", "2", "2", "true", "false", "Q", "10", "1");
        ejecutarConEntrada(codigo, "5\n", "33", "112", "21", "8", "6", "1", "58", "1",
                "5", "5", "5", "5", "true", "false", "Q", "25", "1");
        ejecutarConEntrada(codigo, "8\n", "48", "182", "57", "19", "6", "1", "99", "1",
                "8", "8", "8", "8", "true", "false", "Q", "40", "1");
    }

    private void assertEjecutaFixture(String nombre) throws Exception {
        Path fuente = Path.of("resources", "sinErrores", nombre + ".java");
        Path esperada = Path.of("resources", "sinErrores", nombre + ".expected");
        String codigoFuente = Files.readString(fuente, StandardCharsets.UTF_8);
        String[] salidaEsperada = Files.readAllLines(esperada, StandardCharsets.UTF_8)
                .toArray(String[]::new);

        assertEjecuta(codigoFuente, salidaEsperada);
    }

    private void assertEjecuta(String fuente, String... salidasEsperadas) throws Exception {
        Path fuenteTemporal = Files.createTempFile("ceivm-e2e-", ".java");
        Path codigoTemporal = Files.createTempFile("ceivm-e2e-", ".ceiasm");
        try {
            Files.writeString(fuenteTemporal, fuente, StandardCharsets.UTF_8);
            Traductor.traducir(fuenteTemporal, codigoTemporal);
            ejecutar(Files.readString(codigoTemporal, StandardCharsets.UTF_8), salidasEsperadas);
        } finally {
            Files.deleteIfExists(fuenteTemporal);
            Files.deleteIfExists(codigoTemporal);
        }
    }

    private String traducir(String fuente) throws Exception {
        Path fuenteTemporal = Files.createTempFile("ceivm-e2e-", ".java");
        Path codigoTemporal = Files.createTempFile("ceivm-e2e-", ".ceiasm");
        try {
            Files.writeString(fuenteTemporal, fuente, StandardCharsets.UTF_8);
            Traductor.traducir(fuenteTemporal, codigoTemporal);
            return Files.readString(codigoTemporal, StandardCharsets.UTF_8);
        } finally {
            Files.deleteIfExists(fuenteTemporal);
            Files.deleteIfExists(codigoTemporal);
        }
    }

    private void ejecutar(String codigo, String... salidasEsperadas) throws Exception {
        ejecutarConEntrada(codigo, "", salidasEsperadas);
    }

    private void ejecutarConEntrada(String codigo, String entrada, String... salidasEsperadas)
            throws Exception {
        Path codigoTemporal = Files.createTempFile("ceivm-e2e-", ".ceiasm");
        Path salidaTemporal = Files.createTempFile("ceivm-e2e-", ".log");
        try {
            Files.writeString(codigoTemporal, codigo, StandardCharsets.UTF_8);

            Path java = Path.of(System.getProperty("java.home"), "bin", "java");
            Process proceso = new ProcessBuilder(java.toString(), "-jar",
                    CEIVM_JAR.toAbsolutePath().toString(), codigoTemporal.toString())
                    .redirectErrorStream(true)
                    .redirectOutput(salidaTemporal.toFile())
                    .start();
            try (var stdin = proceso.getOutputStream()) {
                stdin.write(entrada.getBytes(StandardCharsets.UTF_8));
            }
            if (!proceso.waitFor(10, TimeUnit.SECONDS)) {
                proceso.destroyForcibly();
                fail("CeIVM excedió el límite de 10 segundos");
            }

            String salida = Files.readString(salidaTemporal, StandardCharsets.UTF_8);
            String diagnostico = "Salida de CeIVM:\n" + salida + "\nCeIASM generado:\n" + codigo;
            assertEquals(diagnostico, 0, proceso.exitValue());
            String separador = "------------------------------------------------------------------";
            int inicioBanner = salida.indexOf(separador);
            int finBanner = salida.indexOf(separador, inicioBanner + separador.length());
            assertTrue("No se pudo separar el banner de la salida del programa.\n" + diagnostico,
                    inicioBanner >= 0 && finBanner >= 0);
            String salidaPrograma = salida.substring(finBanner + separador.length()).trim();
            assertFalse("CeIVM informó un error de ejecución:\n" + diagnostico,
                    salidaPrograma.contains("Error en tiempo de ejecución"));
            String finEjecucion = "La ejecución del programa finalizó exitosamente.";
            int indiceFin = salidaPrograma.lastIndexOf(finEjecucion);
            assertTrue("CeIVM no confirmó el fin exitoso del programa:\n" + diagnostico, indiceFin >= 0);
            String textoPrograma = salidaPrograma.substring(0, indiceFin).trim();
            String[] lineasPrograma = textoPrograma.isEmpty()
                    ? new String[0]
                    : Arrays.stream(textoPrograma.split("\\R"))
                            .map(String::trim)
                            .toArray(String[]::new);
            assertArrayEquals("La salida del programa no coincide.\n" + diagnostico,
                    salidasEsperadas, lineasPrograma);
        } finally {
            Files.deleteIfExists(codigoTemporal);
            Files.deleteIfExists(salidaTemporal);
        }
    }
}
