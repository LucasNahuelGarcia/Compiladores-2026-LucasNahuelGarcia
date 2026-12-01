class PadreSistema {
    int primero;
    int segundo;
    int tercero;

    void cargar(int a, int b, int c) {
        primero = a;
        segundo = b;
        tercero = c;
    }

}

class HijoSistema extends PadreSistema {
    int propioA;
    int propioB;

}

class Init {
    static void main() {
        var padre = new PadreSistema();
        var hijo = new HijoSistema();

        padre.cargar(1, 2, 3);
        System.printIln(hijo.propioA);

        hijo.cargar(4, 5, 6);
        hijo.propioA = 7;
        hijo.propioB = 8;
        System.printIln(padre.primero);
        System.printIln(padre.segundo);
        System.printIln(padre.tercero);
        System.printIln(hijo.primero);
        System.printIln(hijo.segundo);
        System.printIln(hijo.tercero);
        System.printIln(hijo.propioA);
        System.printIln(hijo.propioB);
    }
}
