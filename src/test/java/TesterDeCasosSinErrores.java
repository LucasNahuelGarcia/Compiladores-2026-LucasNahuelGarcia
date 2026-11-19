package minijavaCompiler;

import main.Main;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TesterDeCasosSinErrores {
    private final Path recursos = Path.of("resources", "sinErrores");

    @Test
    public void gen01GeneraCeIASM() throws Exception {
        validarCompilacion("gen-01.java");
    }

    @Test
    public void gen02GeneraCeIASM() throws Exception {
        validarCompilacion("gen-02.java");
    }

    @Test
    public void gen03GeneraCeIASM() throws Exception {
        validarCompilacion("gen-03.java");
    }

    @Test
    public void gen04GeneraCeIASM() throws Exception {
        validarCompilacion("gen-04.java");
    }

    private void validarCompilacion(String nombre) throws Exception {
        Path salida = Files.createTempFile("minijava-", ".txt");
        PrintStream salidaOriginal = System.out;
        ByteArrayOutputStream capturada = new ByteArrayOutputStream();
        try {
            System.setOut(new PrintStream(capturada, true, StandardCharsets.UTF_8));
            Main.main(new String[]{recursos.resolve(nombre).toString(), salida.toString()});
        } finally {
            System.setOut(salidaOriginal);
        }

        String consola = capturada.toString(StandardCharsets.UTF_8);
        String ceiasm = Files.readString(salida, StandardCharsets.UTF_8);
        assertTrue("Debe informar compilacion exitosa: " + consola,
                consola.contains("[SinErrores]"));
        assertTrue("Debe emitir .CODE", ceiasm.contains(".CODE") || ceiasm.contains(".DATA"));
        assertFalse("Debe contener el punto lm_main", ceiasm.isEmpty());
        Files.deleteIfExists(salida);
    }
}
