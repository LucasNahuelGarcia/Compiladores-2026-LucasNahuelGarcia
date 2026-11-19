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
import analizadorSemantico.ExcepcionSemantica;

public final class GeneradorCeIVM {
    private final TablaSimbolos tabla;
    private final LayoutMemoria layout;
    private final CodigoCeIVM codigo = new CodigoCeIVM();
    private final Map<String, String> etiquetasString = new LinkedHashMap<>();
    private int siguienteEtiqueta = 1;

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

        codigo.codeLabel("lm_main");
        codigo.code("RMEM 64");
        codigo.code("LOADFP");
        codigo.code("LOADSP");
        codigo.code("STOREFP");
        emitirBloque(main.getCuerpo(), true);
        codigo.code("HALT");
        generarDatosYMetodos();
        return codigo.generar();
    }

    private void generarDatosYMetodos() {
        registrarStrings();
        for (EntradaClase clase : tabla.getClases().values()) {
            if (clase.isInterfaz() || esClasePredefinida(clase.getNombre())) continue;
            String vt = "VT_" + clase.getNombre();
            java.util.List<String> entradas = new java.util.ArrayList<>();
            for (EntradaMetodo metodo : clase.getMetodos().values()) {
                if (metodo.isEstatico() || metodo.getClaseDeclaracion() != clase) continue;
                EntradasVT entrada = resolverImplementacion(clase, metodo);
                String nombreImplementacion = entrada.metodo.getClaseDeclaracion().getNombre()
                        + "_" + entrada.metodo.getNombre() + "_" + entrada.metodo.getParametros().size();
                entradas.add("lm_" + nombreImplementacion);
            }
            if (!entradas.isEmpty()) {
                StringBuilder dw = new StringBuilder(vt + ": DW ");
                for (int i = 0; i < entradas.size(); i++) {
                    if (i > 0) dw.append(',');
                    dw.append(entradas.get(i));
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

    private EntradasVT resolverImplementacion(EntradaClase clase, EntradaMetodo declarado) {
        return new EntradasVT(declarado);
    }

    private void emitirMetodo(EntradaMetodo metodo) {
        String etiqueta = "lm_" + metodo.getClaseDeclaracion().getNombre()
                + "_" + metodo.getNombre() + "_" + metodo.getParametros().size();
        codigo.codeLabel(etiqueta);
        codigo.code("LOADFP");
        codigo.code("LOADSP");
        codigo.code("STOREFP");
        if (metodo.getTipoRetorno() == null)
            emitirInicializacionAtributos(metodo.getClaseDeclaracion());
        emitirBloque(metodo.getCuerpo(), false);
        codigo.code("RET " + (metodo.isEstatico() ? metodo.getParametros().size()
                : metodo.getParametros().size() + 1));
    }

    private void emitirConstructorImplicito(EntradaClase clase, EntradaMetodo ctor) {
        String etiqueta = "lm_" + clase.getNombre() + "_" + clase.getNombre() + "_0";
        codigo.codeLabel(etiqueta);
        codigo.code("LOADFP");
        codigo.code("LOADSP");
        codigo.code("STOREFP");
        emitirInicializacionAtributos(clase);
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
                emitirExpresion(nodo.getExpresiones().get(0));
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
                if (!nodo.getExpresiones().isEmpty()) emitirExpresion(nodo.getExpresiones().get(0));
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
        if (ciclo.getInicializacion() != null) emitirExpresion(ciclo.getInicializacion());
        String startLabel = nuevaEtiqueta("for");
        String endLabel = nuevaEtiqueta("endfor");
        codigo.codeLabel(startLabel);
        if (ciclo.getCondicion() != null) {
            emitirExpresion(ciclo.getCondicion());
            codigo.code("BF " + endLabel);
        }
        emitirSentencia(ciclo.getCuerpo(), main);
        if (ciclo.getActualizacion() != null) emitirExpresion(ciclo.getActualizacion());
        codigo.code("JUMP " + startLabel);
        codigo.codeLabel(endLabel);
    }

    private void emitirForMejorado(CicloForAst ciclo, boolean main) {
        throw new UnsupportedOperationException("for each no implementado");
    }

    private void registrarStrings() {
        int id = 1;
        for (EntradaClase clase : tabla.getClases().values()) {
            for (EntradaMetodo metodo : clase.getMetodos().values())
                id = recopilarStrings(metodo.getCuerpo(), id);
        }
    }

    private int recopilarStrings(BloqueAst bloque, int id) {
        if (bloque == null) return id;
        for (SentenciaAst sentencia : bloque.getSentencias())
            id = recopilarStrings(sentencia, id);
        return id;
    }

    private int recopilarStrings(SentenciaAst sentencia, int id) {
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
            case LITERAL_BOOLEAN:
                codigo.code("PUSH " + (nodo.getToken().getLexema().equals("true") ? "1" : "0"));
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
            case PARENTESIS:
                emitirExpresion(nodo.getOperandos().get(0));
                break;
            case NUEVO_OBJETO:
                emitirNuevoObjeto(nodo);
                break;
            case ASIGNACION:
                emitirAsignacion(nodo);
                break;
            case BINARIO:
                emitirExpresion(nodo.getOperandos().get(0));
                emitirExpresion(nodo.getOperandos().get(1));
                codigo.code(instruccionBinaria(nodo.getValor()));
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
        emitirExpresion(derecha);
        if (izquierda instanceof NodoExpresionAst) {
            NodoExpresionAst destino = (NodoExpresionAst) izquierda;
            if (destino.getClase() == NodoExpresionAst.Clase.ACCESO_ATRIBUTO) {
                emitirExpresion(destino.getOperandos().get(0));
                codigo.code("SWAP");
                EntradaAtributo atributo = (EntradaAtributo) destino.getEntidadVinculada();
                codigo.code("STOREREF " + layout.offsetAtributo(atributo));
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

    private void emitirNuevoObjeto(NodoExpresionAst nuevo) {
        EntradaClase clase = tabla.getClase(((analizadorSemantico.TipoReferencia) nuevo.getTipoEscrito()).getNombreClase());
        int tamano = layout.tamanoCIR(clase);
        codigo.code("LOADHL");
        codigo.code("DUP");
        codigo.code("PUSH " + tamano);
        codigo.code("ADD");
        codigo.code("STOREHL");
        codigo.code("DUP");
        codigo.code("PUSH VT_" + clase.getNombre());
        codigo.code("STOREREF 0");
        emitirInicializacionCIR(clase);
        codigo.code("DUP");
    }

    private void emitirLlamada(NodoExpresionAst llamada) {
        if (llamada.getNombre() != null && "debugPrint".equals(llamada.getNombre().getLexema())) {
            for (ExpresionAst argumento : llamada.getOperandos()) emitirExpresion(argumento);
            codigo.code("IPRINT");
            return;
        }

        if (llamada.getClase() == NodoExpresionAst.Clase.LLAMADA_ESTATICA
                && llamada.getTipoEscrito() != null
                && "System".equals(llamada.getTipoEscrito().getNombre())) {
            for (ExpresionAst argumento : llamada.getOperandos()) emitirExpresion(argumento);
            String nombre = llamada.getNombre().getLexema();
            if (nombre.equals("printSln") || nombre.equals("printS")) codigo.code("SPRINT");
            else if (nombre.startsWith("printI")) codigo.code("IPRINT");
            else if (nombre.startsWith("printC")) codigo.code("CPRINT");
            else if (nombre.startsWith("printB")) codigo.code("BPRINT");
            if (nombre.endsWith("ln") || nombre.equals("println")) codigo.code("PRNLN");
            return;
        }

        EntradaMetodo metodo = (EntradaMetodo) llamada.getEntidadVinculada();
        if (metodo == null) throw new IllegalStateException("Llamada sin entidad vinculada");

        if (metodo.isEstatico()) {
            codigo.code("PUSH 0");
            codigo.code("PUSH lm_" + metodo.getClaseDeclaracion().getNombre() + "_"
                    + metodo.getNombre() + "_" + metodo.getParametros().size());
            for (ExpresionAst argumento : llamada.getOperandos()) emitirExpresion(argumento);
        } else if (llamada.getClase() == NodoExpresionAst.Clase.LLAMADA_MIEMBRO) {
            codigo.code("PUSH 0");
            ExpresionAst receptor = llamada.getOperandos().get(0);
            emitirExpresion(receptor);
            codigo.code("DUP");
            codigo.code("LOADREF " + layout.slotMetodo(metodo));
            for (int i = 1; i < llamada.getOperandos().size(); i++) emitirExpresion(llamada.getOperandos().get(i));
        } else {
            codigo.code("PUSH 0");
            codigo.code("LOAD 3");
            codigo.code("DUP");
            codigo.code("LOADREF " + layout.slotMetodo(metodo));
        }
        codigo.code("CALL");
    }

    private String literalString(NodoExpresionAst nodo) {
        String valor = nodo.getValor();
        if (valor == null) valor = nodo.getToken().getLexema();
        if (valor.startsWith("\"")) valor = valor.substring(1, valor.length() - 1);
        return valor;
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
            codigo.code("SWAP");
            codigo.code("STOREREF " + layout.offsetAtributo(atributo));
        }
        codigo.code("DUP");
    }
}
