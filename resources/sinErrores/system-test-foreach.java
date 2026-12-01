class NumeroSistema {
    int valor;
}

class ProcesadorSistema {
    int sumar(int[] valores) {
        int total = 0;
        for (int valor : valores) {
            total = total + valor;
        }
        return total;
    }
}

class Init {
    static void main() {
        int i = 0;
        int[] valores = new int[4];
        for (i = 0; i < valores.length; i++) {
            valores[i] = (i + 1) * 2;
        }

        int filtrada = 0;
        for (int valor : valores) {
            if (valor % 4 == 0) {
                filtrada = filtrada + valor;
            } else {
                filtrada = filtrada + (valor / 2);
            }
        }
        System.printIln(filtrada);

        var procesador = new ProcesadorSistema();
        System.printIln(procesador.sumar(valores));
        int[] vacio = new int[0];
        System.printIln(procesador.sumar(vacio));

        var numeros = new NumeroSistema[2];
        numeros[0] = new NumeroSistema();
        numeros[1] = new NumeroSistema();
        numeros[0].valor = 4;
        numeros[1].valor = 5;
        int sumaObjetos = 0;
        for (NumeroSistema numero : numeros) {
            sumaObjetos = sumaObjetos + numero.valor;
        }
        System.printIln(sumaObjetos);

        int repetida = 0;
        for (int exterior : valores) {
            for (int interior : valores) {
                repetida = repetida + exterior;
            }
        }
        System.printIln(repetida);
    }
}
