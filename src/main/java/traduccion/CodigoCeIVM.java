package traduccion;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class CodigoCeIVM {
    private final List<String> directivasData = new ArrayList<>();
    private final List<String> instruccionesCode = new ArrayList<>();
    private final Map<String, Integer> etiquetas = new LinkedHashMap<>();

    public void data(String linea) {
        directivasData.add(linea);
    }

    public void code(String linea) {
        instruccionesCode.add(linea);
    }

    public void codeLabel(String etiqueta) {
        instruccionesCode.add(etiqueta + ":");
    }

    public void definirEtiqueta(String etiqueta) {
        if (etiquetas.put(etiqueta, instruccionesCode.size()) != null)
            throw new IllegalStateException("Etiqueta repetida: " + etiqueta);
    }

    public String generar() {
        StringBuilder salida = new StringBuilder();
        if (!directivasData.isEmpty()) {
            salida.append(".DATA\n");
            for (String linea : directivasData)
                salida.append(linea).append('\n');
        }
        if (!instruccionesCode.isEmpty()) {
            salida.append(".CODE\n");
            for (String linea : instruccionesCode)
                salida.append(linea).append('\n');
        }
        return salida.toString();
    }
}
