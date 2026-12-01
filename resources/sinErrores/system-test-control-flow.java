class Acumulador {
    int valor;

    void sumar(int cantidad) {
        valor = valor + cantidad;
    }
}

class AcumuladorDoble extends Acumulador {
    void duplicar() {
        valor = valor * 2;
    }
}

class Init {
    static void main() {
        int i;
        var total = new AcumuladorDoble();
        total.sumar(1);

        while (total.valor < 5) {
            total.sumar(1);
        }

        if (total.valor == 5) {
            System.printIln(total.valor);
        } else {
            System.printIln(-1);
        }

        for (i = 1; i <= 3; i++) {
            total.sumar(i);
        }

        System.printIln(total.valor);
        total.duplicar();
        System.printIln(total.valor);
    }
}
