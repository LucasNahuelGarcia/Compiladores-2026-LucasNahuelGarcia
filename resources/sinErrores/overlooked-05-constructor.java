///8&exitosamente

class Aa {
    int x;
    Aa(int p) {
        x = p;
    }
}

class Init {
    static void main() {
        var a = new Aa(8);
        debugPrint(a.x);
    }
}
