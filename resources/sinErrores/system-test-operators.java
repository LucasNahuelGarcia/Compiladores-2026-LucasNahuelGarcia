class Init {
    static void main() {
        int x = 17;
        int y = 5;

        System.printIln(x + y);
        System.printIln(x - y);
        System.printIln(x * y);
        System.printIln(x / y);
        System.printIln(x % y);
        System.printIln(-x);

        int contador = 2;
        contador++;
        System.printIln(contador);
        contador--;
        System.printIln(contador);

        if (x == y) System.printIln(0); else System.printIln(-1);
        if (x == 17) System.printIln(12); else System.printIln(-13);
        if (x != y) System.printIln(1); else System.printIln(-2);
        if (x != 17) System.printIln(-14); else System.printIln(13);
        if (x < y) System.printIln(-3); else System.printIln(2);
        if (x <= 17) System.printIln(3); else System.printIln(-4);
        if (x <= y) System.printIln(-15); else System.printIln(14);
        if (x > y) System.printIln(4); else System.printIln(-5);
        if (y > x) System.printIln(-16); else System.printIln(15);
        if (y >= 5) System.printIln(5); else System.printIln(-6);
        if (y >= x) System.printIln(-17); else System.printIln(16);
        if (!(x == y)) System.printIln(6); else System.printIln(-7);
        if (!false) System.printIln(7); else System.printIln(-8);

        if (!true) System.printIln(-9); else System.printIln(8);
        if (true && (x > y)) System.printIln(9); else System.printIln(-10);
        if (false || (y < x)) System.printIln(10); else System.printIln(-11);
        if (false && (x / y == 3)) System.printIln(-12); else System.printIln(11);
        if (true || (x % y == 0)) System.printIln(12); else System.printIln(-13);
        if (false || false) System.printIln(-18); else System.printIln(17);
    }
}
