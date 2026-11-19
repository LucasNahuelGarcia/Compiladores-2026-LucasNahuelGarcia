///8&2&exitosamente

class Init {
    static void main() {
        var i = 2;
        {
            var i = 8;
            debugPrint(i);
        }
        debugPrint(i);
    }
}
