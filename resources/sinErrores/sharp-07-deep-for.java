///1&2&3&exitosamente

class Init {
    static void main() {
        var i = 0;
        var j = 0;
        for (i = 1; i <= 3; i++) {
            j = 0;
            while (j < i) {
                j++;
            }
            debugPrint(i);
        }
    }
}
