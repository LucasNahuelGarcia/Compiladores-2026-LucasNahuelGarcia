///24&exitosamente

class Aa {
    int fact(int n) {
        if (n <= 1)
            return 1;
        return n * fact(n - 1);
    }
}

class Init {
    static void main() {
        var a = new Aa();
        debugPrint(a.fact(4));
    }
}
