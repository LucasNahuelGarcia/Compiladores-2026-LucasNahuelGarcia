///4&5&exitosamente

class Aa {
    protected int p;
    public int q;
}

class Bb extends Aa {
    void set() {
        p = 4;
        q = 5;
    }
}

class Init {
    static void main() {
        var b = new Bb();
        b.set();
        debugPrint(b.p);
        debugPrint(b.q);
    }
}
