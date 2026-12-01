package traduccion;

import java.util.LinkedHashMap;
import java.util.Map;

import analizadorSemantico.EntradaAtributo;
import analizadorSemantico.EntradaClase;
import analizadorSemantico.EntradaMetodo;
import analizadorSemantico.EntradaParametro;
import analizadorSemantico.TablaSimbolos;
import analizadorSemantico.VariableLocal;
import analizadorSemantico.ast.BloqueAst;
import analizadorSemantico.ast.CicloForAst;
import analizadorSemantico.ast.ExpresionAst;
import analizadorSemantico.ast.NodoExpresionAst;
import analizadorSemantico.ast.NodoSentenciaAst;
import analizadorSemantico.ast.SentenciaAst;

public final class LayoutMemoria {
    private final Map<EntradaAtributo, Integer> atributos = new LinkedHashMap<>();
    private final Map<EntradaMetodo, Integer> metodos = new LinkedHashMap<>();
    private final Map<EntradaClase, Integer> tamanosCIR = new LinkedHashMap<>();
    private final Map<CicloForAst, Integer> arreglosForMejorado = new LinkedHashMap<>();
    private final Map<CicloForAst, Integer> indicesForMejorado = new LinkedHashMap<>();

    public void calcular(TablaSimbolos tabla) {
        for (EntradaClase clase : tabla.getClases().values())
            calcularClase(clase, tabla);

        for (EntradaClase clase : tabla.getClases().values()) {
            for (EntradaMetodo metodo : clase.getMetodos().values()) {
                int siguiente = metodo.isEstatico() ? 3 : 4;
                for (EntradaParametro parametro : metodo.getParametros().values())
                    parametro.setOffset(siguiente++);
                asignarLocales(metodo.getCuerpo(), siguiente);
            }
            for (EntradaMetodo constructor : clase.getConstructores().values()) {
                int siguiente = 4;
                for (EntradaParametro parametro : constructor.getParametros().values())
                    parametro.setOffset(siguiente++);
                asignarLocales(constructor.getCuerpo(), siguiente);
            }
        }
    }

    private void asignarLocales(BloqueAst bloque, int siguiente) {
        if (bloque == null) return;
        for (SentenciaAst sentencia : bloque.getSentencias())
            siguiente = asignarLocales(sentencia, siguiente);
    }

    private int asignarLocales(SentenciaAst sentencia, int siguiente) {
        if (sentencia instanceof BloqueAst)
            return asignarLocalesRecursivo((BloqueAst) sentencia, siguiente);
        if (sentencia instanceof CicloForAst) {
            CicloForAst ciclo = (CicloForAst) sentencia;
            if (ciclo.getForma() == CicloForAst.Forma.MEJORADO) {
                if (ciclo.getEntidadVinculada() instanceof VariableLocal)
                    ((VariableLocal) ciclo.getEntidadVinculada()).setOffset(siguiente++);
                arreglosForMejorado.put(ciclo, siguiente++);
                indicesForMejorado.put(ciclo, siguiente++);
            }
            return asignarLocales(ciclo.getCuerpo(), siguiente);
        }
        if (!(sentencia instanceof NodoSentenciaAst)) return siguiente;
        NodoSentenciaAst nodo = (NodoSentenciaAst) sentencia;
        if (nodo.getClase() == NodoSentenciaAst.Clase.VARIABLE_LOCAL
                && nodo.getEntidadVinculada() instanceof VariableLocal) {
            ((VariableLocal) nodo.getEntidadVinculada()).setOffset(siguiente++);
        }
        for (ExpresionAst expresion : nodo.getExpresiones())
            siguiente = asignarLocales(expresion, siguiente);
        for (SentenciaAst hija : nodo.getSentencias())
            siguiente = asignarLocales(hija, siguiente);
        return siguiente;
    }

    private int asignarLocalesRecursivo(BloqueAst bloque, int siguiente) {
        for (SentenciaAst sentencia : bloque.getSentencias())
            siguiente = asignarLocales(sentencia, siguiente);
        return siguiente;
    }

    private int asignarLocales(ExpresionAst expresion, int siguiente) {
        if (!(expresion instanceof NodoExpresionAst)) return siguiente;
        for (ExpresionAst operando : ((NodoExpresionAst) expresion).getOperandos())
            siguiente = asignarLocales(operando, siguiente);
        return siguiente;
    }

    private void calcularClase(EntradaClase clase, TablaSimbolos tabla) {
        if (tamanosCIR.containsKey(clase) || clase.isInterfaz()) return;
        int siguienteAtributo = 1;
        if (clase.getClaseBase() != null) {
            EntradaClase padre = tabla.getClase(clase.getClaseBase().getNombreClase());
            if (padre != null) {
                calcularClase(padre, tabla);
                siguienteAtributo = tamanosCIR.get(padre);
            }
        }
        for (EntradaAtributo atributo : clase.getAtributos().values()) {
            // getAtributos() incluye copias de miembros heredados después de
            // consolidar la jerarquía. Esos campos ya ocupan espacio en el layout
            // del padre y no deben reasignarse desde la clase hija.
            if (!atributo.isEstatico() && atributo.getClaseDeclaracion() == clase) {
                int offset = siguienteAtributo++;
                atributos.put(atributo.getDeclaracionOriginal(), offset);
                atributo.getDeclaracionOriginal().setOffset(offset);
            }
        }
        tamanosCIR.put(clase, siguienteAtributo);

        int siguienteMetodo = 0;
        if (clase.getClaseBase() != null) {
            EntradaClase padre = tabla.getClase(clase.getClaseBase().getNombreClase());
            if (padre != null) {
                siguienteMetodo = siguienteSlots(padre, tabla);
            }
        }
        for (EntradaMetodo metodo : clase.getMetodos().values()) {
            EntradaMetodo original = metodo.getDeclaracionOriginal();
            if (metodo.isEstatico()) continue;
            Integer heredado = buscarSlotHeredado(clase, metodo, tabla);
            int slot = heredado == null ? siguienteMetodo++ : heredado;
            metodos.put(original, slot);
            original.setVtSlot(slot);
        }
        int constructorIndex = 0;
        for (EntradaMetodo constructor : clase.getConstructores().values())
            constructor.setEtiquetaCodigo("ctor_" + clase.getNombre() + "_" + constructorIndex++);
    }

    private Integer buscarSlotHeredado(EntradaClase clase, EntradaMetodo metodo, TablaSimbolos tabla) {
        EntradaClase padre = clase.getClaseBase() == null ? null
                : tabla.getClase(clase.getClaseBase().getNombreClase());
        while (padre != null) {
            EntradaMetodo heredado = padre.getMetodoPorFirma(metodo.getClaveFirma());
            if (heredado != null) {
                Integer slot = metodos.get(heredado.getDeclaracionOriginal());
                if (slot != null) return slot;
            }
            padre = padre.getClaseBase() == null ? null
                    : tabla.getClase(padre.getClaseBase().getNombreClase());
        }
        return null;
    }

    public int offsetAtributo(EntradaAtributo atributo) {
        Integer offset = atributos.get(atributo.getDeclaracionOriginal());
        if (offset == null) throw new IllegalStateException("Atributo sin layout: " + atributo.getNombre());
        return offset;
    }

    public int tamanoCIR(EntradaClase clase) {
        Integer tamanio = tamanosCIR.get(clase);
        return tamanio == null ? 1 : tamanio;
    }

    public int slotMetodo(EntradaMetodo metodo) {
        Integer slot = metodos.get(metodo.getDeclaracionOriginal());
        if (slot == null) throw new IllegalStateException("Metodo sin layout: " + metodo.getNombre());
        return slot;
    }

    public int offsetArregloForMejorado(CicloForAst ciclo) {
        Integer offset = arreglosForMejorado.get(ciclo);
        if (offset == null) throw new IllegalStateException("For-each sin slot de arreglo");
        return offset;
    }

    public int offsetIndiceForMejorado(CicloForAst ciclo) {
        Integer offset = indicesForMejorado.get(ciclo);
        if (offset == null) throw new IllegalStateException("For-each sin slot de indice");
        return offset;
    }

    private int siguienteSlots(EntradaClase clase, TablaSimbolos tabla) {
        calcularClase(clase, tabla);
        int siguiente = 0;
        for (EntradaMetodo metodo : clase.getMetodos().values()) {
            if (!metodo.isEstatico()) {
                Integer slot = metodos.get(metodo.getDeclaracionOriginal());
                if (slot != null) siguiente = Math.max(siguiente, slot + 1);
            }
        }
        return siguiente;
    }
}
