package traduccion;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import analizadorLexico.AnalizadorLexico;
import analizadorLexico.ExcepcionLexica;
import analizadorSemantico.ExcepcionSemantica;
import analizadorSemantico.TablaSimbolos;
import analizadorSintactico.ExcepcionSintactica;
import analizadorSintactico.Inicial;
import sourcemanager.SourceManager;
import sourcemanager.SourceManagerImpl;

public final class Traductor {
    private Traductor() {
    }

    public static void traducir(Path fuente, Path salida) throws IOException, ExcepcionLexica,
            ExcepcionSintactica, ExcepcionSemantica {
        SourceManager sourceManager = new SourceManagerImpl();
        try {
            sourceManager.open(fuente.toString());
            TablaSimbolos tabla = new Inicial().parse(new AnalizadorLexico(sourceManager));
            tabla.chequearDeclaraciones();
            if (!tabla.getErrores().isEmpty())
                throw tabla.getErrores().get(0);

            LayoutMemoria layout = new LayoutMemoria();
            layout.calcular(tabla);
            GeneradorCeIVM generador = new GeneradorCeIVM(tabla, layout);
            Files.writeString(salida, generador.generar(), StandardCharsets.UTF_8);
        } finally {
            sourceManager.close();
        }
    }
}
