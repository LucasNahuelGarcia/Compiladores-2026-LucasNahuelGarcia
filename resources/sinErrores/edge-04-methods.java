///6&exitosamente

class Aa {
    int suma(int x) {
        var y = x + 2;
        return y;
    }
}

class Init {
    static void main() {
        var a = new Aa();
        debugPrint(a.suma(4));
    }
}
