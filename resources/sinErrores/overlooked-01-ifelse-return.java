///11&exitosamente

class Aa {
    int choose(int x) {
        if (x > 0) {
            return 11;
        } else {
            return 22;
        }
    }
}

class Init {
    static void main() {
        var a = new Aa();
        debugPrint(a.choose(1));
    }
}
