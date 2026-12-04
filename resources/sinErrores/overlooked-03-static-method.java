///18&exitosamente

class Aa {
    static int twice(int x) {
        return x * 2;
    }
}

class Init {
    static void main() {
        var r = Aa.twice(9);
        debugPrint(r);
    }
}
