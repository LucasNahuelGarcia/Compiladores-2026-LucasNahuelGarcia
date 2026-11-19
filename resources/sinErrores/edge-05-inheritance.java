///2&exitosamente

class Aa {
    int x;
    void f() {
        x = 1;
    }
}

class Bb extends Aa {
    void f() {
        x = 2;
    }
}

class Init {
    static void main() {
        var b = new Bb();
        b.f();
        debugPrint(b.x);
    }
}
