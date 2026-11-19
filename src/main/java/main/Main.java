package main;

import java.io.IOException;
import java.nio.file.Path;

import analizadorLexico.ExcepcionLexica;
import analizadorSemantico.ExcepcionSemantica;
import analizadorSintactico.ExcepcionSintactica;
import traduccion.Traductor;

public final class Main {
    private Main() {
    }

    public static void main(String[] args) {
        if (args.length == 1) {
            MainSemantico.main(args);
            return;
        }
        if (args.length != 2) {
            System.out.println("[Error:archivo|0]");
            return;
        }
        try {
            Traductor.traducir(Path.of(args[0]), Path.of(args[1]));
            System.out.println("Compilacion exitosa");
            System.out.println("[SinErrores]");
        } catch (ExcepcionSemantica exception) {
            System.out.println(exception.getMessage());
            System.out.println("[Error:" + exception.getToken().getLexema()
                    + "|" + exception.getToken().getNroLinea() + "]");
        } catch (ExcepcionLexica | ExcepcionSintactica exception) {
            System.out.println(exception.getMessage());
        } catch (IOException exception) {
            System.out.println("[Error:archivo|0]");
        }
    }
}
