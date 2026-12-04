package traduccion;

import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import analizadorSemantico.EntradaAtributo;
import analizadorSemantico.EntradaClase;
import analizadorSemantico.EntradaMetodo;
import analizadorSemantico.EntradaParametro;
import analizadorSemantico.TablaSimbolos;
import analizadorSemantico.Tipo;
import analizadorSemantico.TipoPrimitivo;
import analizadorSemantico.VariableLocal;
import analizadorSemantico.ast.BloqueAst;
import analizadorSemantico.ast.CicloForAst;
import analizadorSemantico.ast.ExpresionAst;
import analizadorSemantico.ast.NodoExpresionAst;
import analizadorSemantico.ast.NodoSentenciaAst;
import analizadorSemantico.ast.SentenciaAst;
import analizadorSemantico.ExcepcionSemantica;

public final class GeneradorCeIVM {
    private final TablaSimbolos tabla;
    private final LayoutMemoria layout;
    private final CodigoCeIVM codigo = new CodigoCeIVM();
    private final Map<String, String> etiquetasString = new LinkedHashMap<>();
    private final Map<EntradaMetodo, String> etiquetasMetodos = new IdentityHashMap<>();
    private int siguienteEtiqueta = 1;
    private EntradaMetodo metodoActual;
    private String etiquetaRetornoMetodo;

    public GeneradorCeIVM(TablaSimbolos tabla, LayoutMemoria layout) {
        this.tabla = tabla;
        this.layout = layout;
    }

    public String generar() {
        EntradaClase init = tabla.getClase("Init");
        if (init == null)
            throw new ExcepcionSemantica(new analizadorLexico.Token(
                    analizadorLexico.TokenType.identificadorDeClase, "Init", 0),
                    "no existe la clase Init");
        EntradaMetodo main = init.getMetodo("main", 0);
        if (main == null || !main.isEstatico())
            throw new ExcepcionSemantica(new analizadorLexico.Token(
                    analizadorLexico.TokenType.identificador, "main", 0),
                    "no existe Init.main estatico");

        prepararEtiquetasMetodos();
        registrarStrings();
        codigo.codeLabel("lm_main");
        codigo.code("RMEM " + layout.reservaMemoriaPrincipal());
        codigo.code("LOADFP");
        codigo.code("LOADSP");
        codigo.code("STOREFP");
        emitirBloque(main.getCuerpo(), true);
        codigo.code("HALT");
        generarDatosYMetodos();
        return codigo.generar();
    }

    private void generarDatosYMetodos() {
        for (EntradaClase clase : tabla.getClases().values()) {
            if (clase.isInterfaz() || esClasePredefinida(clase.getNombre())) continue;
            String vt = "VT_" + clase.getNombre();
            Map<Integer, String> entradas = new LinkedHashMap<>();
            int maxSlot = -1;
            for (EntradaMetodo metodo : clase.getMetodos().values()) {
                if (metodo.isEstatico()) continue;
                int slot = layout.slotMetodo(metodo);
                EntradasVT entrada = resolverImplementacion(metodo);
                entradas.put(slot, entrada.metodo.getCuerpo() == null
                    ? "0" : etiquetaMetodo(entrada.metodo));
                maxSlot = Math.max(maxSlot, slot);
            }
            for (Map.Entry<Integer, EntradaMetodo> interfaz
                    : layout.implementacionesInterfaz(clase).entrySet()) {
                EntradaMetodo implementacion = interfaz.getValue().getDeclaracionOriginal();
                entradas.put(interfaz.getKey(), implementacion.getCuerpo() == null
                        ? "0" : etiquetaMetodo(implementacion));
                maxSlot = Math.max(maxSlot, interfaz.getKey());
            }
            if (maxSlot >= 0) {
                StringBuilder dw = new StringBuilder(vt + ": DW ");
                for (int i = 0; i <= maxSlot; i++) {
                    if (i > 0) dw.append(',');
                    dw.append(entradas.getOrDefault(i, "0"));
                }
                codigo.data(dw.toString());
            } else {
                codigo.data(vt + ": DW 0");
            }

            for (EntradaMetodo metodo : clase.getMetodos().values()) {
                if (metodo.getCuerpo() != null)
                    emitirMetodo(metodo);
            }
            for (EntradaMetodo ctor : clase.getConstructores().values()) {
                if (ctor.getCuerpo() != null) emitirMetodo(ctor);
                else emitirConstructorImplicito(clase, ctor);
            }
        }

        emitirSimpleMalloc();
    }

    private EntradasVT resolverImplementacion(EntradaMetodo declarado) {
        // La consolidación copia métodos heredados sin cuerpo para preservar la firma
        // y el slot en la clase hija. La VT debe apuntar a la declaración que contiene
        // el cuerpo (o a la declaración sobrescrita de la propia clase).
        return new EntradasVT(declarado.getDeclaracionOriginal());
    }

    private void emitirMetodo(EntradaMetodo metodo) {
        String etiqueta = etiquetaMetodo(metodo);
        codigo.codeLabel(etiqueta);
        codigo.code("LOADFP");
        codigo.code("LOADSP");
        codigo.code("STOREFP");
        EntradaMetodo anterior = metodoActual;
        String retornoAnterior = etiquetaRetornoMetodo;
        metodoActual = metodo;
        etiquetaRetornoMetodo = nuevaEtiqueta("return");
        if (metodo.getTipoRetorno() == null)
            emitirInicializacionAtributos(metodo.getClaseDeclaracion());
        emitirBloque(metodo.getCuerpo(), false);
        codigo.code("NOP");
        codigo.codeLabel(etiquetaRetornoMetodo);
        codigo.code("STOREFP");
        codigo.code("RET " + (metodo.isEstatico() ? metodo.getParametros().size()
            : metodo.getParametros().size() + 1));
        metodoActual = anterior;
        etiquetaRetornoMetodo = retornoAnterior;
    }

    private void emitirConstructorImplicito(EntradaClase clase, EntradaMetodo ctor) {
        codigo.codeLabel(etiquetaMetodo(ctor));
        codigo.code("LOADFP");
        codigo.code("LOADSP");
        codigo.code("STOREFP");
        emitirInicializacionAtributos(clase);
        codigo.code("STOREFP");
        codigo.code("RET 1");
    }

    private void emitirBloque(BloqueAst bloque, boolean main) {
        if (bloque == null) return;
        for (SentenciaAst sentencia : bloque.getSentencias()) emitirSentencia(sentencia, main);
    }

    private void emitirSentencia(SentenciaAst sentencia, boolean main) {
        if (sentencia instanceof CicloForAst) {
            emitirFor((CicloForAst) sentencia, main);
            return;
        }
        if (sentencia instanceof BloqueAst) {
            emitirBloque((BloqueAst) sentencia, main);
            return;
        }
        if (!(sentencia instanceof NodoSentenciaAst)) return;
        NodoSentenciaAst nodo = (NodoSentenciaAst) sentencia;
        switch (nodo.getClase()) {
            case EXPRESION:
                ExpresionAst expresion = nodo.getExpresiones().get(0);
                emitirExpresion(expresion);
                descartarResultado(expresion);
                break;
            case VARIABLE_LOCAL:
                if (!nodo.getExpresiones().isEmpty()) {
                    emitirExpresion(nodo.getExpresiones().get(0));
                    if (nodo.getEntidadVinculada() instanceof VariableLocal) {
                        VariableLocal local = (VariableLocal) nodo.getEntidadVinculada();
                        codigo.code("STORE " + local.getOffset());
                    }
                }
                break;
            case RETURN:
                if (!nodo.getExpresiones().isEmpty()) {
                    emitirExpresion(nodo.getExpresiones().get(0));
                }
                if (!main && metodoActual != null) {
                    int offsetRetorno = metodoActual.getParametros().size()
                            + (metodoActual.isEstatico() ? 3 : 4);
                    codigo.code("STORE " + offsetRetorno);
                }
                if (main) {
                    codigo.code("HALT");
                } else if (metodoActual != null) {
                    codigo.code("JUMP " + etiquetaRetornoMetodo);
                }
                break;
            case IF:
                emitirIf(nodo, main);
                break;
            case WHILE:
                emitirWhile(nodo, main);
                break;
            default:
                break;
        }
    }

    private void emitirIf(NodoSentenciaAst nodo, boolean main) {
        String elseLabel = nuevaEtiqueta("else");
        String endLabel = nuevaEtiqueta("endif");
        emitirExpresion(nodo.getExpresiones().get(0));
        codigo.code("BF " + elseLabel);
        emitirSentencia(nodo.getSentencias().get(0), main);
        codigo.code("JUMP " + endLabel);
        codigo.codeLabel(elseLabel);
        if (nodo.getSentencias().size() > 1)
            emitirSentencia(nodo.getSentencias().get(1), main);
        else
            codigo.code("NOP");
        codigo.codeLabel(endLabel);
    }

    private void emitirWhile(NodoSentenciaAst nodo, boolean main) {
        String startLabel = nuevaEtiqueta("while");
        String endLabel = nuevaEtiqueta("endwhile");
        codigo.codeLabel(startLabel);
        emitirExpresion(nodo.getExpresiones().get(0));
        codigo.code("BF " + endLabel);
        emitirSentencia(nodo.getSentencias().get(0), main);
        codigo.code("JUMP " + startLabel);
        codigo.codeLabel(endLabel);
    }

    private void emitirFor(CicloForAst ciclo, boolean main) {
        if (ciclo.getForma() == CicloForAst.Forma.MEJORADO) {
            emitirForMejorado(ciclo, main);
            return;
        }
        if (ciclo.getInicializacion() != null) {
            emitirExpresion(ciclo.getInicializacion());
            descartarResultado(ciclo.getInicializacion());
        }
        String startLabel = nuevaEtiqueta("for");
        String endLabel = nuevaEtiqueta("endfor");
        codigo.codeLabel(startLabel);
        if (ciclo.getCondicion() != null) {
            emitirExpresion(ciclo.getCondicion());
            codigo.code("BF " + endLabel);
        }
        emitirSentencia(ciclo.getCuerpo(), main);
        if (ciclo.getActualizacion() != null) {
            emitirExpresion(ciclo.getActualizacion());
            descartarResultado(ciclo.getActualizacion());
        }
        codigo.code("JUMP " + startLabel);
        codigo.codeLabel(endLabel);
    }

    private void emitirForMejorado(CicloForAst ciclo, boolean main) {
        if (!(ciclo.getEntidadVinculada() instanceof VariableLocal))
            throw new IllegalStateException("For-each sin variable local vinculada");

        VariableLocal variable = (VariableLocal) ciclo.getEntidadVinculada();
        int offsetArreglo = layout.offsetArregloForMejorado(ciclo);
        int offsetIndice = layout.offsetIndiceForMejorado(ciclo);
        String inicio = nuevaEtiqueta("foreach");
        String fin = nuevaEtiqueta("endforeach");

        emitirExpresion(ciclo.getIterable());
        codigo.code("STORE " + offsetArreglo);
        codigo.code("PUSH 0");
        codigo.code("STORE " + offsetIndice);

        codigo.codeLabel(inicio);
        codigo.code("LOAD " + offsetIndice);
        codigo.code("LOAD " + offsetArreglo);
        codigo.code("LOADREF 0");
        codigo.code("LT");
        codigo.code("BF " + fin);

        codigo.code("LOAD " + offsetArreglo);
        codigo.code("LOAD " + offsetIndice);
        codigo.code("PUSH 1");
        codigo.code("ADD");
        codigo.code("ADD");
        codigo.code("LOADREF 0");
        codigo.code("STORE " + variable.getOffset());

        emitirSentencia(ciclo.getCuerpo(), main);
        codigo.code("LOAD " + offsetIndice);
        codigo.code("PUSH 1");
        codigo.code("ADD");
        codigo.code("STORE " + offsetIndice);
        codigo.code("JUMP " + inicio);
        codigo.codeLabel(fin);
    }

    private void registrarStrings() {
        int id = 1;
        for (EntradaClase clase : tabla.getClases().values()) {
            for (EntradaMetodo metodo : clase.getMetodos().values())
                id = recopilarStrings(metodo.getCuerpo(), id);
            for (EntradaMetodo constructor : clase.getConstructores().values())
                id = recopilarStrings(constructor.getCuerpo(), id);
        }
    }

    private int recopilarStrings(BloqueAst bloque, int id) {
        if (bloque == null) return id;
        for (SentenciaAst sentencia : bloque.getSentencias())
            id = recopilarStrings(sentencia, id);
        return id;
    }

    private int recopilarStrings(SentenciaAst sentencia, int id) {
        if (sentencia instanceof BloqueAst)
            return recopilarStrings((BloqueAst) sentencia, id);
        if (sentencia instanceof CicloForAst) {
            CicloForAst ciclo = (CicloForAst) sentencia;
            if (ciclo.getInicializacion() != null) id = recopilarStrings(ciclo.getInicializacion(), id);
            if (ciclo.getCondicion() != null) id = recopilarStrings(ciclo.getCondicion(), id);
            if (ciclo.getActualizacion() != null) id = recopilarStrings(ciclo.getActualizacion(), id);
            if (ciclo.getIterable() != null) id = recopilarStrings(ciclo.getIterable(), id);
            return recopilarStrings(ciclo.getCuerpo(), id);
        }
        if (!(sentencia instanceof NodoSentenciaAst)) return id;
        NodoSentenciaAst nodo = (NodoSentenciaAst) sentencia;
        for (ExpresionAst expresion : nodo.getExpresiones()) id = recopilarStrings(expresion, id);
        for (SentenciaAst hija : nodo.getSentencias()) id = recopilarStrings(hija, id);
        return id;
    }

    private int recopilarStrings(ExpresionAst expresion, int id) {
        if (!(expresion instanceof NodoExpresionAst)) return id;
        NodoExpresionAst nodo = (NodoExpresionAst) expresion;
        if (nodo.getClase() == NodoExpresionAst.Clase.LITERAL_STRING) {
            String valor = literalString(nodo);
            if (!etiquetasString.containsKey(valor)) {
                StringBuilder dw = new StringBuilder("S" + id + ": DW ");
                for (int i = 0; i < valor.length(); i++) {
                    if (i > 0) dw.append(',');
                    dw.append((int) valor.charAt(i));
                }
                dw.append(',').append('0');
                codigo.data(dw.toString());
                etiquetasString.put(valor, "S" + id++);
            }
        }
        for (ExpresionAst operando : nodo.getOperandos()) id = recopilarStrings(operando, id);
        return id;
    }

    private void emitirExpresion(ExpresionAst expresion) {
        if (!(expresion instanceof NodoExpresionAst)) return;
        NodoExpresionAst nodo = (NodoExpresionAst) expresion;
        switch (nodo.getClase()) {
            case LITERAL_INT:
                codigo.code("PUSH " + nodo.getToken().getLexema());
                break;
            case LITERAL_CHAR:
                codigo.code("PUSH " + valorLiteralChar(nodo.getToken().getLexema()));
                break;
            case LITERAL_BOOLEAN:
                codigo.code("PUSH " + (nodo.getToken().getLexema().equals("true") ? "1" : "0"));
                break;
            case LITERAL_NULL:
                codigo.code("PUSH 0");
                break;
            case LITERAL_STRING:
                String etiqueta = etiquetasString.get(literalString(nodo));
                if (etiqueta == null)
                    throw new IllegalStateException("Literal String sin registro: " + literalString(nodo));
                codigo.code("PUSH " + etiqueta);
                break;
            case THIS:
                codigo.code("LOAD 3");
                break;
            case VARIABLE:
                emitirVariable(nodo, false);
                break;
            case ACCESO_ATRIBUTO:
                emitirExpresion(nodo.getOperandos().get(0));
                if (nodo.getEntidadVinculada() instanceof EntradaAtributo) {
                    EntradaAtributo atributo = (EntradaAtributo) nodo.getEntidadVinculada();
                    codigo.code(atributo == tabla.getAtributoLengthArreglo()
                            ? "LOADREF 0" : "LOADREF " + layout.offsetAtributo(atributo));
                }
                break;
            case PARENTESIS:
                emitirExpresion(nodo.getOperandos().get(0));
                break;
            case NUEVO_OBJETO:
                emitirNuevoObjeto(nodo);
                break;
            case NUEVO_ARREGLO:
                emitirNuevoArreglo(nodo);
                break;
            case ACCESO_INDICE:
                emitirDireccionIndice(nodo);
                codigo.code("LOADREF 0");
                break;
            case ASIGNACION:
                emitirAsignacion(nodo);
                break;
            case BINARIO:
                if (nodo.getValor().equals("&&") || nodo.getValor().equals("||")) {
                    emitirLogicoCortocircuito(nodo);
                } else {
                    emitirExpresion(nodo.getOperandos().get(0));
                    emitirExpresion(nodo.getOperandos().get(1));
                    codigo.code(instruccionBinaria(nodo.getValor()));
                }
                break;
            case UNARIO:
                emitirExpresion(nodo.getOperandos().get(0));
                codigo.code(nodo.getValor().equals("!") ? "NOT" : nodo.getValor().equals("-") ? "NEG" : "NOP");
                break;
            case LLAMADA_IMPLICITA:
            case LLAMADA_ESTATICA:
            case LLAMADA_MIEMBRO:
                emitirLlamada(nodo);
                break;
            case INCREMENTO:
                emitirIncremento(nodo);
                break;
            default:
                break;
        }
    }

    private void emitirVariable(NodoExpresionAst nodo, boolean ladoIzquierdo) {
        if (nodo.getEntidadVinculada() instanceof VariableLocal) {
            VariableLocal local = (VariableLocal) nodo.getEntidadVinculada();
            codigo.code(ladoIzquierdo ? "STORE " + local.getOffset() : "LOAD " + local.getOffset());
        } else if (nodo.getEntidadVinculada() instanceof EntradaParametro) {
            EntradaParametro parametro = (EntradaParametro) nodo.getEntidadVinculada();
            codigo.code(ladoIzquierdo ? "STORE " + parametro.getOffset() : "LOAD " + parametro.getOffset());
        } else if (nodo.getEntidadVinculada() instanceof EntradaAtributo) {
            EntradaAtributo atributo = (EntradaAtributo) nodo.getEntidadVinculada();
            codigo.code("LOAD 3");
            if (!ladoIzquierdo) codigo.code("LOADREF " + layout.offsetAtributo(atributo));
        }
    }

    private void emitirAsignacion(NodoExpresionAst asignacion) {
        ExpresionAst izquierda = asignacion.getOperandos().get(0);
        ExpresionAst derecha = asignacion.getOperandos().get(1);
        NodoExpresionAst destino = izquierda instanceof NodoExpresionAst
                ? (NodoExpresionAst) izquierda : null;

        // Java evalúa el receptor y el índice del destino antes del valor asignado.
        if (destino != null && destino.getClase() == NodoExpresionAst.Clase.ACCESO_ATRIBUTO) {
            emitirExpresion(destino.getOperandos().get(0));
            codigo.code("STORE " + layout.temporal(asignacion, 0));
        } else if (destino != null && destino.getClase() == NodoExpresionAst.Clase.ACCESO_INDICE) {
            emitirExpresion(destino.getOperandos().get(0));
            codigo.code("STORE " + layout.temporal(asignacion, 0));
            emitirExpresion(destino.getOperandos().get(1));
            codigo.code("STORE " + layout.temporal(asignacion, 1));
        }

        emitirExpresion(derecha);
        // La asignación produce el valor asignado. La copia queda en la pila mientras
        // la otra se consume al escribir el destino, lo que permite encadenarlas.
        codigo.code("DUP");
        if (destino != null) {
            if (destino.getClase() == NodoExpresionAst.Clase.ACCESO_ATRIBUTO) {
                codigo.code("LOAD " + layout.temporal(asignacion, 0));
                codigo.code("SWAP");
                EntradaAtributo atributo = (EntradaAtributo) destino.getEntidadVinculada();
                codigo.code("STOREREF " + layout.offsetAtributo(atributo));
            } else if (destino.getClase() == NodoExpresionAst.Clase.ACCESO_INDICE) {
                codigo.code("LOAD " + layout.temporal(asignacion, 0));
                codigo.code("LOAD " + layout.temporal(asignacion, 1));
                codigo.code("PUSH 1");
                codigo.code("ADD");
                codigo.code("ADD");
                codigo.code("SWAP");
                codigo.code("STOREREF 0");
            } else if (destino.getEntidadVinculada() instanceof EntradaAtributo) {
                EntradaAtributo atributo = (EntradaAtributo) destino.getEntidadVinculada();
                codigo.code("LOAD 3");
                codigo.code("SWAP");
                codigo.code("STOREREF " + layout.offsetAtributo(atributo));
            } else {
                emitirVariable(destino, true);
            }
        }
    }

    private void descartarResultado(ExpresionAst expresion) {
        Tipo tipo = expresion.getTipo();
        if (tipo != null && (!(tipo instanceof TipoPrimitivo)
                || ((TipoPrimitivo) tipo).getPrimitivo() != TipoPrimitivo.Primitivo.VOID))
            codigo.code("POP");
    }

    private void emitirNuevoObjeto(NodoExpresionAst nuevo) {
        EntradaClase clase = tabla.getClase(((analizadorSemantico.TipoReferencia) nuevo.getTipoEscrito()).getNombreClase());
        int tamano = layout.tamanoCIR(clase);
        codigo.code("PUSH 0");
        codigo.code("PUSH " + tamano);
        codigo.code("PUSH simple_malloc");
        codigo.code("CALL");
        codigo.code("DUP");
        codigo.code("PUSH VT_" + clase.getNombre());
        codigo.code("STOREREF 0");
        emitirInicializacionCIR(clase);
        EntradaMetodo constructor = (EntradaMetodo) nuevo.getEntidadVinculada();

        int temporalObjeto = layout.temporal(nuevo, 0);
        codigo.code("STORE " + temporalObjeto);
        for (int i = 0; i < nuevo.getOperandos().size(); i++) {
            emitirExpresion(nuevo.getOperandos().get(i));
            codigo.code("STORE " + layout.temporal(nuevo, i + 1));
        }

        codigo.code("PUSH 0");
        for (int i = nuevo.getOperandos().size() - 1; i >= 0; i--)
            codigo.code("LOAD " + layout.temporal(nuevo, i + 1));
        codigo.code("LOAD " + temporalObjeto);
        codigo.code("PUSH " + etiquetaMetodo(constructor));
        codigo.code("CALL");
        codigo.code("POP");
        codigo.code("LOAD " + temporalObjeto);
    }

    private void emitirNuevoArreglo(NodoExpresionAst nuevo) {
        String etiquetaLongitud = nuevaEtiqueta("array_length");
        codigo.data(etiquetaLongitud + ": DW 0");
        emitirExpresion(nuevo.getOperandos().get(0));
        codigo.code("PUSH " + etiquetaLongitud);
        codigo.code("SWAP");
        codigo.code("STOREREF 0");
        codigo.code("PUSH " + etiquetaLongitud);
        codigo.code("LOADREF 0");
        codigo.code("PUSH 1");
        codigo.code("ADD");
        codigo.code("PUSH 0");
        codigo.code("SWAP");
        codigo.code("PUSH simple_malloc");
        codigo.code("CALL");
        codigo.code("DUP");
        codigo.code("PUSH " + etiquetaLongitud);
        codigo.code("LOADREF 0");
        codigo.code("STOREREF 0");
    }

    private void emitirDireccionIndice(NodoExpresionAst acceso) {
        emitirExpresion(acceso.getOperandos().get(0));
        emitirExpresion(acceso.getOperandos().get(1));
        codigo.code("PUSH 1");
        codigo.code("ADD");
        codigo.code("ADD");
    }

    private void emitirLogicoCortocircuito(NodoExpresionAst logico) {
        String operador = logico.getValor();
        String resultadoCorto = nuevaEtiqueta(operador.equals("&&") ? "and_false" : "or_true");
        String fin = nuevaEtiqueta("logic_end");
        emitirExpresion(logico.getOperandos().get(0));
        codigo.code((operador.equals("&&") ? "BF " : "BT ") + resultadoCorto);
        emitirExpresion(logico.getOperandos().get(1));
        codigo.code("JUMP " + fin);
        codigo.codeLabel(resultadoCorto);
        codigo.code("PUSH " + (operador.equals("&&") ? "0" : "1"));
        codigo.codeLabel(fin);
    }

    private void emitirLlamada(NodoExpresionAst llamada) {
        EntradaMetodo metodo = (EntradaMetodo) llamada.getEntidadVinculada();
        if (metodo == null) throw new IllegalStateException("Llamada sin entidad vinculada");

        if (esDebugPrintPredefinido(metodo)) {
            if (!llamada.getOperandos().isEmpty()) {
                ExpresionAst argumento = llamada.getOperandos().get(0);
                emitirExpresion(argumento);
                codigo.code(instruccionImpresion(argumento.getTipo()));
            }
            return;
        }

        if (llamada.getClase() == NodoExpresionAst.Clase.LLAMADA_ESTATICA
                && llamada.getTipoEscrito() != null
                && "System".equals(llamada.getTipoEscrito().getNombre())) {
            if ("read".equals(llamada.getNombre().getLexema())) {
                codigo.code("READ");
                return;
            }
            for (ExpresionAst argumento : llamada.getOperandos()) emitirExpresion(argumento);
            String nombre = llamada.getNombre().getLexema();
            if (nombre.equals("printSln") || nombre.equals("printS")) codigo.code("SPRINT");
            else if (nombre.startsWith("printI")) codigo.code("IPRINT");
            else if (nombre.startsWith("printC")) codigo.code("CPRINT");
            else if (nombre.startsWith("printB")) codigo.code("BPRINT");
            if (nombre.endsWith("ln") || nombre.equals("println")) codigo.code("PRNLN");
            return;
        }

        if (metodo.isEstatico()) {
            codigo.code("PUSH 0");
            emitirArgumentosEnOrden(llamada, 0);
            emitirArgumentosDesdeTemporales(llamada, 0);
            codigo.code("PUSH " + etiquetaMetodo(metodo));
        } else if (llamada.getClase() == NodoExpresionAst.Clase.LLAMADA_MIEMBRO) {
            ExpresionAst receptor = llamada.getOperandos().get(0);
            emitirExpresion(receptor);
            codigo.code("STORE " + layout.temporal(llamada, 0));
            emitirArgumentosEnOrden(llamada, 1);
            codigo.code("PUSH 0");
            emitirArgumentosDesdeTemporales(llamada, 1);
            codigo.code("LOAD " + layout.temporal(llamada, 0));
            codigo.code("DUP");
            codigo.code("LOADREF 0");
            codigo.code("LOADREF " + layout.slotMetodo(metodo));
        } else {
            codigo.code("PUSH 0");
            emitirArgumentosEnOrden(llamada, 0);
            emitirArgumentosDesdeTemporales(llamada, 0);
            codigo.code("LOAD 3");
            codigo.code("DUP");
            codigo.code("LOADREF 0");
            codigo.code("LOADREF " + layout.slotMetodo(metodo));
        }
        codigo.code("CALL");
    }

    private void emitirArgumentosEnOrden(NodoExpresionAst llamada, int desde) {
        for (int i = desde; i < llamada.getOperandos().size(); i++) {
            emitirExpresion(llamada.getOperandos().get(i));
            codigo.code("STORE " + layout.temporal(llamada, i));
        }
    }

    private void emitirArgumentosDesdeTemporales(NodoExpresionAst llamada, int desde) {
        for (int i = llamada.getOperandos().size() - 1; i >= desde; i--)
            codigo.code("LOAD " + layout.temporal(llamada, i));
    }

    private String etiquetaMetodo(EntradaMetodo metodo) {
        EntradaMetodo original = metodo.getDeclaracionOriginal();
        String etiqueta = etiquetasMetodos.get(original);
        if (etiqueta != null) return etiqueta;
        return etiquetaMetodoBase(original);
    }

    private String etiquetaMetodoBase(EntradaMetodo metodo) {
        return "lm_" + metodo.getClaseDeclaracion().getNombre() + "_"
                + metodo.getNombre() + "_" + metodo.getSufijoFirma();
    }

    private void prepararEtiquetasMetodos() {
        Map<String, List<EntradaMetodo>> grupos = new LinkedHashMap<>();
        Set<EntradaMetodo> vistos = Collections.newSetFromMap(new IdentityHashMap<>());

        for (EntradaClase clase : tabla.getClases().values()) {
            for (EntradaMetodo metodo : clase.getMetodos().values())
                agregarMetodoParaEtiquetas(metodo, vistos, grupos);
            for (EntradaMetodo constructor : clase.getConstructores().values())
                agregarMetodoParaEtiquetas(constructor, vistos, grupos);
        }

        Set<String> etiquetasOcupadas = new HashSet<>(grupos.keySet());
        for (Map.Entry<String, List<EntradaMetodo>> grupo : grupos.entrySet()) {
            String base = grupo.getKey();
            List<EntradaMetodo> declaraciones = grupo.getValue();
            if (declaraciones.size() == 1) {
                etiquetasMetodos.put(declaraciones.get(0), base);
                continue;
            }

            int sufijo = 1;
            for (EntradaMetodo declaracion : declaraciones) {
                String etiqueta = base + "__" + sufijo++;
                while (!etiquetasOcupadas.add(etiqueta))
                    etiqueta = base + "__" + sufijo++;
                etiquetasMetodos.put(declaracion, etiqueta);
            }
        }
    }

    private void agregarMetodoParaEtiquetas(EntradaMetodo metodo, Set<EntradaMetodo> vistos,
                                             Map<String, List<EntradaMetodo>> grupos) {
        EntradaMetodo original = metodo.getDeclaracionOriginal();
        if (!vistos.add(original)) return;
        grupos.computeIfAbsent(etiquetaMetodoBase(original), ignorado -> new ArrayList<>())
                .add(original);
    }

    private boolean esDebugPrintPredefinido(EntradaMetodo metodo) {
        EntradaMetodo original = metodo.getDeclaracionOriginal();
        EntradaClase object = tabla.getClase("Object");
        return object != null && original.getClaseDeclaracion() == object
                && original.isEstatico() && "debugPrint".equals(original.getNombre());
    }

    private String instruccionImpresion(analizadorSemantico.Tipo tipo) {
        if (tipo instanceof analizadorSemantico.TipoPrimitivo) {
            switch (((analizadorSemantico.TipoPrimitivo) tipo).getPrimitivo()) {
                case BOOLEAN: return "BPRINT";
                case CHAR: return "CPRINT";
                default: return "IPRINT";
            }
        }
        if (tipo instanceof analizadorSemantico.TipoReferencia
                && "String".equals(((analizadorSemantico.TipoReferencia) tipo).getNombreClase()))
            return "SPRINT";
        return "IPRINT";
    }

    private int valorLiteralChar(String lexema) {
        String valor = lexema.substring(1, lexema.length() - 1);
        if (valor.length() == 1) return valor.charAt(0);
        if (valor.length() != 2 || valor.charAt(0) != '\\')
            throw new IllegalArgumentException("Literal char no soportado: " + lexema);
        switch (valor.charAt(1)) {
            case 'n': return '\n';
            case 'r': return '\r';
            case 't': return '\t';
            case '\\': return '\\';
            case '\'': return '\'';
            case '"': return '"';
            default: return valor.charAt(1);
        }
    }

    private String literalString(NodoExpresionAst nodo) {
        String valor = nodo.getValor();
        if (valor == null) valor = nodo.getToken().getLexema();
        if (valor.startsWith("\"")) valor = valor.substring(1, valor.length() - 1);
        StringBuilder decodificado = new StringBuilder(valor.length());
        for (int i = 0; i < valor.length(); i++) {
            char actual = valor.charAt(i);
            if (actual != '\\') {
                decodificado.append(actual);
                continue;
            }
            if (++i >= valor.length())
                throw new IllegalArgumentException("Escape String incompleto");
            switch (valor.charAt(i)) {
                case 'n': decodificado.append('\n'); break;
                case 'r': decodificado.append('\r'); break;
                case 't': decodificado.append('\t'); break;
                case 'b': decodificado.append('\b'); break;
                case 'f': decodificado.append('\f'); break;
                case '\\': decodificado.append('\\'); break;
                case '\'': decodificado.append('\''); break;
                case '"': decodificado.append('"'); break;
                default: throw new IllegalArgumentException(
                        "Escape String no soportado: \\" + valor.charAt(i));
            }
        }
        return decodificado.toString();
    }

    private String instruccionBinaria(String operador) {
        switch (operador) {
            case "+": return "ADD";
            case "-": return "SUB";
            case "*": return "MUL";
            case "/": return "DIV";
            case "%": return "MOD";
            case "==": return "EQ";
            case "!=": return "NE";
            case "<": return "LT";
            case "<=": return "LE";
            case ">": return "GT";
            case ">=": return "GE";
            case "&&": return "AND";
            case "||": return "OR";
            default: throw new IllegalArgumentException("Operador no soportado: " + operador);
        }
    }

    private boolean esClasePredefinida(String nombre) {
        return nombre.equals("Object") || nombre.equals("String") || nombre.equals("System");
    }

    private void emitirSimpleMalloc() {
        codigo.codeLabel("simple_heap_init");
        codigo.code("RET 0");
        codigo.codeLabel("simple_malloc");
        codigo.code("LOADFP");
        codigo.code("LOADSP");
        codigo.code("STOREFP");
        codigo.code("LOADHL");
        codigo.code("DUP");
        codigo.code("PUSH 1");
        codigo.code("ADD");
        codigo.code("STORE 4");
        codigo.code("LOAD 3");
        codigo.code("ADD");
        codigo.code("STOREHL");
        codigo.code("STOREFP");
        codigo.code("RET 1");
    }

    private String nuevaEtiqueta(String prefijo) {
        return prefijo + siguienteEtiqueta++;
    }

    private static final class EntradasVT {
        private final EntradaMetodo metodo;
        private EntradasVT(EntradaMetodo metodo) { this.metodo = metodo; }
    }

    private void emitirIncremento(NodoExpresionAst incremento) {
        ExpresionAst operando = incremento.getOperandos().get(0);
        if (!(operando instanceof NodoExpresionAst)) return;
        NodoExpresionAst destino = (NodoExpresionAst) operando;
        int cambio = incremento.getValor().equals("++") ? 1 : -1;

        if (destino.getClase() == NodoExpresionAst.Clase.ACCESO_ATRIBUTO) {
            EntradaAtributo atributo = (EntradaAtributo) destino.getEntidadVinculada();
            int temporalReceptor = layout.temporal(incremento, 0);
            emitirExpresion(destino.getOperandos().get(0));
            codigo.code("STORE " + temporalReceptor);
            codigo.code("LOAD " + temporalReceptor);
            codigo.code("LOADREF " + layout.offsetAtributo(atributo));
            codigo.code("DUP");
            codigo.code("PUSH " + cambio);
            codigo.code("ADD");
            codigo.code("LOAD " + temporalReceptor);
            codigo.code("SWAP");
            codigo.code("STOREREF " + layout.offsetAtributo(atributo));
            return;
        }

        if (destino.getClase() == NodoExpresionAst.Clase.ACCESO_INDICE) {
            int temporalArreglo = layout.temporal(incremento, 0);
            int temporalIndice = layout.temporal(incremento, 1);
            emitirExpresion(destino.getOperandos().get(0));
            codigo.code("STORE " + temporalArreglo);
            emitirExpresion(destino.getOperandos().get(1));
            codigo.code("STORE " + temporalIndice);

            emitirDireccionIndiceTemporales(temporalArreglo, temporalIndice);
            codigo.code("LOADREF 0");
            codigo.code("DUP");
            codigo.code("PUSH " + cambio);
            codigo.code("ADD");
            emitirDireccionIndiceTemporales(temporalArreglo, temporalIndice);
            codigo.code("SWAP");
            codigo.code("STOREREF 0");
            return;
        }

        if (destino.getEntidadVinculada() instanceof VariableLocal) {
            VariableLocal local = (VariableLocal) destino.getEntidadVinculada();
            codigo.code("LOAD " + local.getOffset());
            codigo.code("DUP");
            codigo.code("PUSH " + cambio);
            codigo.code("ADD");
            codigo.code("STORE " + local.getOffset());
        } else if (destino.getEntidadVinculada() instanceof EntradaParametro) {
            EntradaParametro parametro = (EntradaParametro) destino.getEntidadVinculada();
            codigo.code("LOAD " + parametro.getOffset());
            codigo.code("DUP");
            codigo.code("PUSH " + cambio);
            codigo.code("ADD");
            codigo.code("STORE " + parametro.getOffset());
        } else if (destino.getEntidadVinculada() instanceof EntradaAtributo) {
            EntradaAtributo atributo = (EntradaAtributo) destino.getEntidadVinculada();
            codigo.code("LOAD 3");
            codigo.code("LOADREF " + layout.offsetAtributo(atributo));
            codigo.code("DUP");
            codigo.code("PUSH " + cambio);
            codigo.code("ADD");
            codigo.code("LOAD 3");
            codigo.code("SWAP");
            codigo.code("STOREREF " + layout.offsetAtributo(atributo));
        }
    }

    private void emitirDireccionIndiceTemporales(int temporalArreglo, int temporalIndice) {
        codigo.code("LOAD " + temporalArreglo);
        codigo.code("LOAD " + temporalIndice);
        codigo.code("PUSH 1");
        codigo.code("ADD");
        codigo.code("ADD");
    }

    private void emitirInicializacionAtributos(EntradaClase clase) {
        EntradaClase actual = clase;
        java.util.List<EntradaAtributo> atributos = new java.util.ArrayList<>();
        java.util.List<EntradaClase> cadena = new java.util.ArrayList<>();
        while (actual != null) {
            cadena.add(actual);
            if (actual.getClaseBase() == null) break;
            actual = tabla.getClase(actual.getClaseBase().getNombreClase());
        }
        for (int i = cadena.size() - 1; i >= 0; i--) {
            for (EntradaAtributo atributo : cadena.get(i).getAtributos().values()) {
                if (!atributo.isEstatico()) atributos.add(atributo);
            }
        }
        for (EntradaAtributo atributo : atributos) {
            codigo.code("PUSH 0");
            codigo.code("LOAD 3");
            codigo.code("SWAP");
            codigo.code("STOREREF " + layout.offsetAtributo(atributo));
        }
    }

    private void emitirInicializacionCIR(EntradaClase clase) {
        java.util.List<EntradaAtributo> atributos = new java.util.ArrayList<>();
        EntradaClase actual = clase;
        java.util.List<EntradaClase> cadena = new java.util.ArrayList<>();
        while (actual != null) {
            cadena.add(actual);
            if (actual.getClaseBase() == null) break;
            actual = tabla.getClase(actual.getClaseBase().getNombreClase());
        }
        for (int i = cadena.size() - 1; i >= 0; i--) {
            for (EntradaAtributo atributo : cadena.get(i).getAtributos().values()) {
                if (!atributo.isEstatico()) atributos.add(atributo);
            }
        }
        for (EntradaAtributo atributo : atributos) {
            codigo.code("DUP");
            codigo.code("PUSH 0");
            codigo.code("STOREREF " + layout.offsetAtributo(atributo));
        }
    }
}
