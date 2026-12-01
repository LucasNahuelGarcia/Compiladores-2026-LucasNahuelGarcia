class CeldaSistema {
    int valor;
}

class Init {
    static void main() {
        int longitud = 2 + 1;
        int[] numeros = new int[longitud];
        boolean[] banderas = new boolean[2];
        char[] letras = new char[2];
        var palabras = new String[2];
        var celdas = new CeldaSistema[2];
        int i = 0;

        while (i < numeros.length) {
            numeros[i] = (i + 1) * 10;
            i++;
        }
        System.printIln(numeros.length);
        System.printIln(numeros[0]);
        System.printIln(numeros[1]);
        System.printIln(numeros[2]);

        banderas[0] = true;
        banderas[1] = false;
        System.printBln(banderas[0]);
        System.printBln(banderas[1]);
        System.printIln(banderas.length);

        letras[0] = 'A';
        letras[1] = 'Z';
        System.printCln(letras[0]);
        System.printCln(letras[1]);

        palabras[0] = "uno";
        palabras[1] = "dos";
        System.printSln(palabras[0]);
        System.printSln(palabras[1]);

        celdas[0] = new CeldaSistema();
        celdas[0].valor = 37;
        System.printIln(celdas[0].valor);
        if (celdas[1] == null) System.printIln(1); else System.printIln(0);

        int[] calculados = new int[numeros.length - 1];
        System.printIln(calculados.length);

        int vuelta = 0;
        while (vuelta < 2) {
            int[] temporal = new int[vuelta + 1];
            temporal[0] = vuelta + 8;
            System.printIln(temporal.length);
            System.printIln(temporal[0]);
            vuelta++;
        }

        int[] vacios = new int[0];
        System.printIln(vacios.length);
    }
}
