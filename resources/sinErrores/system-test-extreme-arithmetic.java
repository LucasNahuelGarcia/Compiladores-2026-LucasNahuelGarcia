interface Proveedor<T> {
    T obtener();
}

class Caja<T> implements Proveedor<T> {
    private T valor;

    Caja(T valor) {
        this.valor = valor;
    }

    T obtener() {
        return valor;
    }
}

sealed interface Proyectable permits CalculadoraBase {
    int proyectar(int valor);
}

non-sealed class CalculadoraBase implements Proyectable {
    protected int base;
    protected int factor;

    CalculadoraBase(int entrada) {
        base = entrada;
        factor = 2;
    }

    final int escalar(int valor) {
        return (valor * factor) + base;
    }

    int proyectar(int valor) {
        return valor + base;
    }
}

final class CalculadoraHija extends CalculadoraBase {
    CalculadoraHija(int entrada) {
        base = entrada;
        factor = 4;
    }

    int proyectar(int valor) {
        return (valor * valor) + base;
    }
}

class OperacionesEstaticas {
    <T> static T identidad(T valor) {
        return valor;
    }

    static int cocienteYResto(int valor, int divisor) {
        return ((valor / divisor) * 10) + (valor % divisor);
    }

    static int usarDespacho(Proyectable calculadora, int valor) {
        return calculadora.proyectar(valor);
    }

    static int combinar(int primero, int segundo) {
        return (primero * 10) + segundo;
    }

    static int combinar(boolean valor) {
        if (valor) return 1;
        else return 0;
    }
}

class Init {
    static void main() {
        int entrada = System.read() - 48;
        var original = new CalculadoraHija(entrada);
        var caja = new Caja<CalculadoraHija>(original);
        var calculadora = OperacionesEstaticas.identidad(caja.obtener());

        System.printIln(calculadora.escalar(entrada + 2));
        System.printIln(OperacionesEstaticas.cocienteYResto(entrada * 7, 3));
        System.printIln(OperacionesEstaticas.usarDespacho(calculadora, entrada - 1));

        int[] muestras = new int[3];
        int i = 0;
        for (i = 0; i < muestras.length; i++) {
            muestras[i] = entrada + i;
        }
        int total = 0;
        for (int muestra : muestras) {
            if ((muestra % 2) == 0) total = total + muestra;
            else total = total + 1;
        }
        System.printIln(total);

        int restante = 3;
        int producto = 1;
        while (restante > 0) {
            producto = producto * restante;
            restante--;
        }
        System.printIln(producto);

        if (((entrada != 0) && (entrada <= 8)) || false) System.printIln(1);
        else System.printIln(0);
        System.printIln(OperacionesEstaticas.combinar(entrada, total));
        System.printIln(OperacionesEstaticas.combinar(true));

        int izquierda = 0;
        int derecha = 0;
        izquierda = derecha = entrada;
        System.printIln(izquierda);
        System.printIln(derecha);

        int contador = entrada;
        int anterior = contador++;
        contador--;
        System.printIln(anterior);
        System.printIln(contador);

        boolean[] banderas = new boolean[2];
        banderas[0] = true;
        banderas[1] = false;
        if (banderas[0] && !banderas[1]) System.printBln(banderas[0]);
        else System.printBln(banderas[1]);
        System.printBln(banderas[1]);

        char[] marcas = new char[1];
        marcas[0] = 'Q';
        System.printCln(marcas[0]);

        var referencias = new CalculadoraBase[1];
        referencias[0] = calculadora;
        System.printIln(referencias[0].escalar(entrada));
        if (referencias[0] == null) System.printIln(0);
        else System.printIln(1);
    }
}
