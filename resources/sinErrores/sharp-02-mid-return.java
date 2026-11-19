///7&exitosamente

class Aa {
    int choose(int x) {
        if (x == 1)
            return 7;
        return 9;
    }
}

class Init {
    static void main() {
        var a = new Aa();
        debugPrint(a.choose(1));
    }
}
