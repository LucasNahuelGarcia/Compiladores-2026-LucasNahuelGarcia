package traduccion;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.IdentityHashMap;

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
    private final Map<NodoExpresionAst, int[]> temporales = new IdentityHashMap<>();
    private final Map<EntradaMetodo, Integer> slotsInterfaz = new IdentityHashMap<>();
    private final Map<EntradaClase, Map<Integer, EntradaMetodo>> implementacionesInterfaz = new IdentityHashMap<>();
    private int reservaMemoriaPrincipal = 64;

    public void calcular(TablaSimbolos tabla) {
        for (EntradaClase clase : tabla.getClases().values())
            calcularClase(clase, tabla);

        asignarSlotsInterfaz(tabla);
        asignarImplementacionesInterfaz(tabla);

        for (EntradaClase clase : tabla.getClases().values()) {
            for (EntradaMetodo metodo : clase.getMetodos().values()) {
                int siguiente = metodo.isEstatico() ? 3 : 4;
                for (EntradaParametro parametro : metodo.getParametros().values())
                    parametro.setOffset(siguiente++);
                siguiente = asignarLocales(metodo.getCuerpo(), siguiente);
                siguiente = asignarTemporales(metodo.getCuerpo(), siguiente);
                reservaMemoriaPrincipal = Math.max(reservaMemoriaPrincipal, siguiente - 3);
            }
            for (EntradaMetodo constructor : clase.getConstructores().values()) {
                int siguiente = 4;
                for (EntradaParametro parametro : constructor.getParametros().values())
                    parametro.setOffset(siguiente++);
                siguiente = asignarLocales(constructor.getCuerpo(), siguiente);
                siguiente = asignarTemporales(constructor.getCuerpo(), siguiente);
                reservaMemoriaPrincipal = Math.max(reservaMemoriaPrincipal, siguiente - 3);
            }
        }
    }

    private void asignarSlotsInterfaz(TablaSimbolos tabla) {
        int siguiente = 0;
        for (Integer slot : metodos.values()) siguiente = Math.max(siguiente, slot + 1);
        for (EntradaClase interfaz : tabla.getClases().values()) {
            if (!interfaz.isInterfaz()) continue;
            for (EntradaMetodo metodo : interfaz.getMetodos().values()) {
                EntradaMetodo original = metodo.getDeclaracionOriginal();
                if (!metodo.isEstatico() && !slotsInterfaz.containsKey(original))
                    slotsInterfaz.put(original, siguiente++);
            }
        }
    }

    private void asignarImplementacionesInterfaz(TablaSimbolos tabla) {
        for (EntradaClase clase : tabla.getClases().values()) {
            if (clase.isInterfaz()) continue;
            Map<Integer, EntradaMetodo> implementaciones = new LinkedHashMap<>();
            for (EntradaClase interfaz : interfacesDe(clase, tabla)) {
                for (EntradaMetodo requerido : interfaz.getMetodos().values()) {
                    if (requerido.isEstatico()) continue;
                    Integer slot = slotsInterfaz.get(requerido.getDeclaracionOriginal());
                    EntradaMetodo implementacion = buscarImplementacion(clase, requerido);
                    if (slot != null && implementacion != null)
                        implementaciones.put(slot, implementacion.getDeclaracionOriginal());
                }
            }
            implementacionesInterfaz.put(clase, implementaciones);
        }
    }

    private java.util.Set<EntradaClase> interfacesDe(EntradaClase clase, TablaSimbolos tabla) {
        java.util.Set<EntradaClase> resultado = new java.util.LinkedHashSet<>();
        EntradaClase actual = clase;
        while (actual != null) {
            for (analizadorSemantico.TipoReferencia referencia : actual.getInterfaces()) {
                EntradaClase interfaz = tabla.getClase(referencia.getNombreClase());
                agregarInterfazYAncestros(interfaz, tabla, resultado);
            }
            actual = actual.getClaseBase() == null
                    ? null : tabla.getClase(actual.getClaseBase().getNombreClase());
        }
        return resultado;
    }

    private void agregarInterfazYAncestros(EntradaClase interfaz, TablaSimbolos tabla,
            java.util.Set<EntradaClase> resultado) {
        if (interfaz == null || !resultado.add(interfaz)) return;
        for (analizadorSemantico.TipoReferencia padre : interfaz.getInterfaces())
            agregarInterfazYAncestros(tabla.getClase(padre.getNombreClase()), tabla, resultado);
    }

    private EntradaMetodo buscarImplementacion(EntradaClase clase, EntradaMetodo requerido) {
        EntradaMetodo exacta = clase.getMetodoPorFirma(requerido.getClaveFirma());
        if (exacta != null && !exacta.isEstatico() && exacta.getCuerpo() != null) return exacta;
        java.util.List<EntradaMetodo> candidatos = clase.getMetodos(requerido.getNombre(),
                requerido.getParametros().size());
        EntradaMetodo encontrada = null;
        for (EntradaMetodo candidato : candidatos) {
            if (candidato.isEstatico() || candidato.getCuerpo() == null) continue;
            if (encontrada != null) return null;
            encontrada = candidato;
        }
        return encontrada;
    }

    private int asignarLocales(BloqueAst bloque, int siguiente) {
        if (bloque == null) return siguiente;
        for (SentenciaAst sentencia : bloque.getSentencias())
            siguiente = asignarLocales(sentencia, siguiente);
        return siguiente;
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

    private int asignarTemporales(BloqueAst bloque, int siguiente) {
        if (bloque == null) return siguiente;
        for (SentenciaAst sentencia : bloque.getSentencias())
            siguiente = asignarTemporales(sentencia, siguiente);
        return siguiente;
    }

    private int asignarTemporales(SentenciaAst sentencia, int siguiente) {
        if (sentencia instanceof BloqueAst)
            return asignarTemporales((BloqueAst) sentencia, siguiente);
        if (sentencia instanceof CicloForAst) {
            CicloForAst ciclo = (CicloForAst) sentencia;
            siguiente = asignarTemporales(ciclo.getInicializacion(), siguiente);
            siguiente = asignarTemporales(ciclo.getCondicion(), siguiente);
            siguiente = asignarTemporales(ciclo.getActualizacion(), siguiente);
            siguiente = asignarTemporales(ciclo.getIterable(), siguiente);
            return asignarTemporales(ciclo.getCuerpo(), siguiente);
        }
        if (!(sentencia instanceof NodoSentenciaAst)) return siguiente;
        NodoSentenciaAst nodo = (NodoSentenciaAst) sentencia;
        for (ExpresionAst expresion : nodo.getExpresiones())
            siguiente = asignarTemporales(expresion, siguiente);
        for (SentenciaAst hija : nodo.getSentencias())
            siguiente = asignarTemporales(hija, siguiente);
        return siguiente;
    }

    private int asignarTemporales(ExpresionAst expresion, int siguiente) {
        if (!(expresion instanceof NodoExpresionAst)) return siguiente;
        NodoExpresionAst nodo = (NodoExpresionAst) expresion;
        int cantidad = 0;
        switch (nodo.getClase()) {
            case LLAMADA_MIEMBRO:
                cantidad = nodo.getOperandos().size(); // receptor más argumentos
                break;
            case LLAMADA_IMPLICITA:
            case LLAMADA_ESTATICA:
                cantidad = nodo.getOperandos().size();
                break;
            case NUEVO_OBJETO:
                cantidad = nodo.getOperandos().size() + 1; // objeto y argumentos
                break;
            case ASIGNACION:
                ExpresionAst destino = nodo.getOperandos().get(0);
                if (destino instanceof NodoExpresionAst) {
                    NodoExpresionAst nodoDestino = (NodoExpresionAst) destino;
                    if (nodoDestino.getClase() == NodoExpresionAst.Clase.ACCESO_ATRIBUTO)
                        cantidad = 1;
                    else if (nodoDestino.getClase() == NodoExpresionAst.Clase.ACCESO_INDICE)
                        cantidad = 2;
                }
                break;
            case INCREMENTO:
                ExpresionAst operando = nodo.getOperandos().get(0);
                if (operando instanceof NodoExpresionAst) {
                    NodoExpresionAst destinoIncremento = (NodoExpresionAst) operando;
                    if (destinoIncremento.getClase() == NodoExpresionAst.Clase.ACCESO_ATRIBUTO)
                        cantidad = 1;
                    else if (destinoIncremento.getClase() == NodoExpresionAst.Clase.ACCESO_INDICE)
                        cantidad = 2;
                }
                break;
            default:
                break;
        }
        if (cantidad > 0) {
            int[] slots = new int[cantidad];
            for (int i = 0; i < cantidad; i++) slots[i] = siguiente++;
            temporales.put(nodo, slots);
        }
        for (ExpresionAst operando : nodo.getOperandos())
            siguiente = asignarTemporales(operando, siguiente);
        return siguiente;
    }

    public int temporal(NodoExpresionAst expresion, int indice) {
        int[] slots = temporales.get(expresion);
        if (slots == null || indice < 0 || indice >= slots.length)
            throw new IllegalStateException("Temporal sin layout para " + expresion.getClase());
        return slots[indice];
    }

    public int reservaMemoriaPrincipal() {
        return reservaMemoriaPrincipal;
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
        EntradaMetodo original = metodo.getDeclaracionOriginal();
        Integer slot = metodos.get(original);
        if (slot == null) slot = slotsInterfaz.get(original);
        if (slot == null) throw new IllegalStateException("Metodo sin layout: " + metodo.getNombre());
        return slot;
    }

    public Map<Integer, EntradaMetodo> implementacionesInterfaz(EntradaClase clase) {
        Map<Integer, EntradaMetodo> implementaciones = implementacionesInterfaz.get(clase);
        return implementaciones == null ? java.util.Collections.emptyMap()
                : java.util.Collections.unmodifiableMap(implementaciones);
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
