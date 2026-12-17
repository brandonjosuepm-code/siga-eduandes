import com.sun.net.httpserver.*;
import java.io.*;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * SIGA - Sistema Integrado de Gestión Académica (Plataforma EduAndes)
 * Proyecto Programación II - Arquitectura Orientada a Objetos (Java Puro)
 * Compilar: javac SigaEduAndesApp.java
 * Ejecutar: java SigaEduAndesApp -> Abrir http://localhost:8080
 */
public class SigaEduAndesApp {
    private static final RepositorioAcademico repo = new RepositorioAcademico();
    private static final Map<String, Usuario> sesiones = new HashMap<>();

    public static void main(String[] args) throws IOException {
        repo.inicializarDatos();
        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);
        server.createContext("/", SigaEduAndesApp::enrutar);
        server.setExecutor(null);
        server.start();
        System.out.println("=================================================================");
        System.out.println("  SIGA EduAndes activo en: http://localhost:8080");
        System.out.println("=================================================================");
    }

    private static void enrutar(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        String method = ex.getRequestMethod();
        String sid = leerCookie(ex, "SIGA_SID");
        Usuario actual = sid != null ? sesiones.get(sid) : null;

        if (path.equals("/login") && method.equals("POST")) {
            Map<String, String> f = parsearForm(ex);
            Usuario u = repo.autenticar(f.get("user"), f.get("pass"));
            if (u != null) {
                String token = UUID.randomUUID().toString();
                sesiones.put(token, u);
                ex.getResponseHeaders().add("Set-Cookie", "SIGA_SID=" + token + "; Path=/; HttpOnly");
                redirigir(ex, "/panel?sec=inicio");
            } else {
                enviarHtml(ex, VistaSIGA.paginaLogin("Usuario o contraseña incorrectos. Intente nuevamente."));
            }
            return;
        }

        if (path.equals("/logout")) {
            if (sid != null) sesiones.remove(sid);
            ex.getResponseHeaders().add("Set-Cookie", "SIGA_SID=; Path=/; Max-Age=0");
            redirigir(ex, "/");
            return;
        }

        if (actual == null) {
            if (path.equals("/")) enviarHtml(ex, VistaSIGA.paginaLogin(null));
            else redirigir(ex, "/");
            return;
        }

        String query = ex.getRequestURI().getQuery();
        String sec = (query != null && query.startsWith("sec=")) ? query.substring(4) : "inicio";

        if (path.equals("/panel") && method.equals("GET")) {
            enviarHtml(ex, actual.renderizarPanel(sec, repo));
        } else if (path.equals("/accion") && method.equals("POST")) {
            Map<String, String> f = parsearForm(ex);
            String redir = actual.procesarAccion(f, repo);
            redirigir(ex, "/panel?sec=" + redir);
        } else {
            redirigir(ex, "/panel?sec=inicio");
        }
    }

    private static Map<String, String> parsearForm(HttpExchange ex) throws IOException {
        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        Map<String, String> map = new HashMap<>();
        for (String pair : body.split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2) {
                map.put(URLDecoder.decode(kv[0], StandardCharsets.UTF_8),
                        URLDecoder.decode(kv[1], StandardCharsets.UTF_8));
            }
        }
        return map;
    }

    private static String leerCookie(HttpExchange ex, String nombre) {
        List<String> cookies = ex.getRequestHeaders().get("Cookie");
        if (cookies == null) return null;
        for (String h : cookies) {
            for (String c : h.split(";")) {
                String[] kv = c.trim().split("=", 2);
                if (kv.length == 2 && kv[0].equals(nombre)) return kv[1];
            }
        }
        return null;
    }

    private static void redirigir(HttpExchange ex, String url) throws IOException {
        ex.getResponseHeaders().add("Location", url);
        ex.sendResponseHeaders(302, -1);
        ex.close();
    }

    private static void enviarHtml(HttpExchange ex, String html) throws IOException {
        byte[] b = html.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
        ex.sendResponseHeaders(200, b.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(b); }
    }
}

// ============================================================================
// 1. ABSTRACCIÓN Y ENCAPSULAMIENTO: Clase Base Abstracta Usuario
// ============================================================================
abstract class Usuario {
    private final String codigo;
    private final String nombre;
    private final String username;
    private final String password;

    public Usuario(String codigo, String nombre, String username, String password) {
        if (codigo == null || !codigo.matches("\\d{5}")) {
            throw new IllegalArgumentException("Código debe tener 5 dígitos");
        }
        this.codigo = codigo;
        this.nombre = nombre;
        this.username = username;
        this.password = password;
    }

    public boolean validar(String u, String p) { return username.equals(u) && password.equals(p); }
    public String getCodigo() { return codigo; }
    public String getNombre() { return nombre; }
    public abstract String getRol();
    public abstract String renderizarPanel(String seccion, RepositorioAcademico repo);
    public abstract String procesarAccion(Map<String, String> form, RepositorioAcademico repo);
}

// ============================================================================
// 2. HERENCIA Y POLIMORFISMO: Subclase Docente
// ============================================================================
class Docente extends Usuario {
    public Docente(String c, String n, String u, String p) { super(c, n, u, p); }
    @Override public String getRol() { return "DOCENTE TITULAR"; }

    @Override
    public String renderizarPanel(String sec, RepositorioAcademico repo) {
        StringBuilder sb = new StringBuilder();
        if ("tareas".equals(sec)) {
            sb.append("<div class='card'><h3>Publicar Nueva Tarea - Programación II (PRO-204)</h3>")
              .append("<form method='POST' action='/accion'><input type='hidden' name='op' value='crear_tarea'>")
              .append("<div class='row'><input name='titulo' placeholder='Título de la tarea o laboratorio' required>")
              .append("<input type='date' name='fecha' required></div>")
              .append("<textarea name='desc' placeholder='Consigna, criterios de evaluación y formato de entrega...' required></textarea>")
              .append("<button class='btn-primary' type='submit'>Publicar en Aula Virtual</button></form></div>");

            sb.append("<div class='card'><h3>Gestión de Tareas Publicadas y Entregas Recibidas</h3>");
            for (Tarea t : repo.getTareas()) {
                sb.append("<div class='task-box'><form method='POST' action='/accion' class='row'>")
                  .append("<input type='hidden' name='op' value='editar_tarea'><input type='hidden' name='id' value='").append(t.getId()).append("'>")
                  .append("<input name='titulo' value='").append(t.getTitulo()).append("' required>")
                  .append("<input name='desc' value='").append(t.getDescripcion()).append("' required>")
                  .append("<input type='date' name='fecha' value='").append(t.getFechaLimite()).append("' required>")
                  .append("<button class='btn-outline' type='submit'>Modificar</button></form>");
                List<Entrega> ents = repo.getEntregasPorTarea(t.getId());
                sb.append("<div class='sub-list'><b>Entregas de Estudiantes (").append(ents.size()).append("/5):</b> ");
                if (ents.isEmpty()) sb.append("Sin entregas registradas aún.");
                for (Entrega e : ents) {
                    sb.append("<span class='pill'>[").append(e.getCodigoEst()).append("] ").append(e.getNombreEst())
                      .append(" → ").append(e.getArchivo()).append(" (").append(e.getFechaEnvio()).append(")</span> ");
                }
                sb.append("</div></div>");
            }
            sb.append("</div>");
        } else if ("asistencias".equals(sec)) {
            sb.append("<div class='card'><h3>Control de Asistencia - Ingeniería de Sistemas (Turno Mañana)</h3>")
              .append("<form method='POST' action='/accion'><input type='hidden' name='op' value='asistencia'>")
              .append("<label>Fecha de Clase:</label><input type='date' name='fechaAsist' value='").append(LocalDate.now()).append("' required>")
              .append("<table class='siga-table'><tr><th>CÓDIGO</th><th>ESTUDIANTE</th><th>ESTADO</th></tr>");
            for (Estudiante e : repo.getEstudiantes()) {
                sb.append("<tr><td><b>").append(e.getCodigo()).append("</b></td><td>").append(e.getNombre()).append("</td><td>")
                  .append("<select name='est_").append(e.getCodigo()).append("'>")
                  .append("<option value='PRESENTE'>PRESENTE</option><option value='TARDANZA'>TARDANZA</option>")
                  .append("<option value='FALTA'>FALTA</option></select></td></tr>");
            }
            sb.append("</table><br><button class='btn-primary' type='submit'>Guardar Asistencia en SIGA</button></form></div>");

            sb.append("<div class='card'><h3>Historial de Asistencias Registradas</h3><table class='siga-table'>")
              .append("<tr><th>FECHA</th><th>CÓDIGO</th><th>ESTUDIANTE</th><th>ESTADO</th></tr>");
            for (Asistencia a : repo.getAsistencias()) {
                sb.append("<tr><td>").append(a.getFecha()).append("</td><td>").append(a.getCodigoEst())
                  .append("</td><td>").append(a.getNombreEst()).append("</td><td><span class='badge-blue'>").append(a.getEstado()).append("</span></td></tr>");
            }
            sb.append("</table></div>");
        } else {
            sb.append(VistaSIGA.bannerBienvenida(this, repo));
        }
        return VistaSIGA.shellDashboard(this, sec, sb.toString());
    }

    @Override
    public String procesarAccion(Map<String, String> f, RepositorioAcademico repo) {
        String op = f.getOrDefault("op", "");
        if ("crear_tarea".equals(op)) {
            repo.agregarTarea(f.get("titulo"), f.get("desc"), f.get("fecha"));
            return "tareas";
        } else if ("editar_tarea".equals(op)) {
            repo.editarTarea(Integer.parseInt(f.get("id")), f.get("titulo"), f.get("desc"), f.get("fecha"));
            return "tareas";
        } else if ("asistencia".equals(op)) {
            String fecha = f.get("fechaAsist");
            for (Estudiante e : repo.getEstudiantes()) {
                String est = f.get("est_" + e.getCodigo());
                if (est != null) repo.registrarAsistencia(new Asistencia(fecha, e.getCodigo(), e.getNombre(), est));
            }
            return "asistencias";
        }
        return "inicio";
    }
}

// ============================================================================
// 3. HERENCIA Y POLIMORFISMO: Subclase Estudiante
// ============================================================================
class Estudiante extends Usuario {
    public Estudiante(String c, String n, String u, String p) { super(c, n, u, p); }
    @Override public String getRol() { return "ESTUDIANTE REGULAR"; }

    @Override
    public String renderizarPanel(String sec, RepositorioAcademico repo) {
        StringBuilder sb = new StringBuilder();
        if ("tareas".equals(sec)) {
            sb.append("<div class='card'><h3>Aula Virtual - Tareas y Entregas (PRO-204 Programación II)</h3>");
            for (Tarea t : repo.getTareas()) {
                Entrega mia = repo.buscarEntrega(t.getId(), getCodigo());
                sb.append("<div class='task-box'><div style='display:flex;justify-content:space-between'>")
                  .append("<h4>#").append(t.getId()).append(" · ").append(t.getTitulo()).append("</h4>")
                  .append("<span class='badge-outline'>Fecha límite: ").append(t.getFechaLimite()).append("</span></div>")
                  .append("<p>").append(t.getDescripcion()).append("</p>")
                  .append("<p>Estado de entrega: <b>").append(mia != null
                      ? "<span style='color:#0369a1'>ENTREGADO (" + mia.getArchivo() + " · " + mia.getFechaEnvio() + ")</span>"
                      : "<span style='color:#475569'>PENDIENTE DE ENTREGA</span>").append("</b></p>")
                  .append("<form method='POST' action='/accion' class='row'>")
                  .append("<input type='hidden' name='op' value='subir_entrega'><input type='hidden' name='idTarea' value='").append(t.getId()).append("'>")
                  .append("<input name='archivo' placeholder='Archivo a subir (ej. Practica_").append(getCodigo()).append(".zip)' required>")
                  .append("<input name='nota' placeholder='Comentario o enlace de repositorio'>")
                  .append("<button class='btn-primary' type='submit'>").append(mia != null ? "Actualizar Entrega" : "Subir Tarea").append("</button></form></div>");
            }
            sb.append("</div>");
        } else if ("asistencias".equals(sec)) {
            sb.append("<div class='card'><h3>Mis Asistencias - Gestión 2-2026</h3><table class='siga-table'>")
              .append("<tr><th>FECHA</th><th>MATERIA</th><th>ESTADO</th></tr>");
            for (Asistencia a : repo.getAsistenciasPorEstudiante(getCodigo())) {
                sb.append("<tr><td>").append(a.getFecha()).append("</td><td>(PRO-204) PROGRAMACIÓN II</td><td><span class='badge-blue'>")
                  .append(a.getEstado()).append("</span></td></tr>");
            }
            sb.append("</table></div>");
        } else if ("materias".equals(sec)) {
            sb.append("<div class='card'><h3>Módulos Inscritos - GESTIÓN ACTUAL (INGENIERÍA DE SISTEMAS)</h3>")
              .append("<table class='siga-table'><tr><th>GESTIÓN</th><th>MATERIA</th><th>MÓDULO</th><th>DOCENTE</th><th>TURNO</th><th>AULA</th></tr>")
              .append("<tr><td>2-2026</td><td>(ALA-202) ÁLGEBRA LINEAL APLICADA</td><td>1</td><td>DR. RODRIGO ALEJANDRO VARGAS</td><td>MAÑANA</td><td>AULA 8</td></tr>")
              .append("<tr><td>2-2026</td><td>(FDS-201) FUNDAMENTOS DE ING. DE SISTEMAS</td><td>2</td><td>MG. PATRICIA ELENA SALAZAR</td><td>MAÑANA</td><td>AULA 8</td></tr>")
              .append("<tr><td>2-2026</td><td>(EST-203) ESTADÍSTICA I</td><td>3</td><td>LIC. FERNANDO JAVIER CALDERÓN</td><td>MAÑANA</td><td>AULA 14</td></tr>")
              .append("<tr><td>2-2026</td><td><b>(PRO-204) PROGRAMACIÓN II</b></td><td>4</td><td>ING. CARLOS EDUARDO MENDOZA</td><td>MAÑANA</td><td>AULA 4</td></tr>")
              .append("</table></div>");
        } else {
            sb.append(VistaSIGA.bannerBienvenida(this, repo));
        }
        return VistaSIGA.shellDashboard(this, sec, sb.toString());
    }

    @Override
    public String procesarAccion(Map<String, String> f, RepositorioAcademico repo) {
        if ("subir_entrega".equals(f.get("op"))) {
            repo.guardarEntrega(Integer.parseInt(f.get("idTarea")), getCodigo(), getNombre(), f.get("archivo"), f.get("nota"));
            return "tareas";
        }
        return "inicio";
    }
}

// ============================================================================
// 4. CLASES DE DOMINIO ENCAPSULADAS
// ============================================================================
class Tarea {
    private final int id;
    private String titulo, descripcion, fechaLimite;
    public Tarea(int id, String t, String d, String f) { this.id = id; titulo = t; descripcion = d; fechaLimite = f; }
    public int getId() { return id; }
    public String getTitulo() { return titulo; }
    public void setTitulo(String t) { titulo = t; }
    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String d) { descripcion = d; }
    public String getFechaLimite() { return fechaLimite; }
    public void setFechaLimite(String f) { fechaLimite = f; }
}

class Entrega {
    private final int idTarea;
    private final String codigoEst, nombreEst;
    private String archivo, fechaEnvio;
    public Entrega(int id, String cod, String nom, String arc) {
        idTarea = id; codigoEst = cod; nombreEst = nom; actualizar(arc);
    }
    public void actualizar(String arc) {
        archivo = arc;
        fechaEnvio = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
    }
    public int getIdTarea() { return idTarea; }
    public String getCodigoEst() { return codigoEst; }
    public String getNombreEst() { return nombreEst; }
    public String getArchivo() { return archivo; }
    public String getFechaEnvio() { return fechaEnvio; }
}

class Asistencia {
    private final String fecha, codigoEst, nombreEst, estado;
    public Asistencia(String f, String c, String n, String e) { fecha = f; codigoEst = c; nombreEst = n; estado = e; }
    public String getFecha() { return fecha; }
    public String getCodigoEst() { return codigoEst; }
    public String getNombreEst() { return nombreEst; }
    public String getEstado() { return estado; }
}

// ============================================================================
// 5. REPOSITORIO EN MEMORIA E INTERFAZ VISUAL AZUL Y BLANCO (SIGA EduAndes)
// ============================================================================
class RepositorioAcademico {
    private final List<Usuario> usuarios = new ArrayList<>();
    private final List<Tarea> tareas = new ArrayList<>();
    private final List<Entrega> entregas = new ArrayList<>();
    private final List<Asistencia> asistencias = new ArrayList<>();
    private int seq = 1;

    public void inicializarDatos() {
        usuarios.add(new Docente("10482", "Ing. Carlos Eduardo Mendoza", "cmendoza", "Doc2026*"));
        usuarios.add(new Estudiante("24815", "Valeria Sofía Rojas", "vrojas", "Est24815"));
        usuarios.add(new Estudiante("24903", "Mateo Alejandro Quispe", "mquispe", "Est24903"));
        usuarios.add(new Estudiante("25119", "Camila Fernanda Torrez", "ctorrez", "Est25119"));
        usuarios.add(new Estudiante("25340", "Sebastián Andrés Mamani", "smamani", "Est25340"));
        usuarios.add(new Estudiante("25678", "Luciana Gabriela Paredes", "lparedes", "Est25678"));
        agregarTarea("Laboratorio 1: Pilares de POO", "Implementar jerarquía de clases abstractas, herencia y polimorfismo en Java.", "2026-12-22");
    }

    public Usuario autenticar(String u, String p) {
        return usuarios.stream().filter(x -> x.validar(u, p)).findFirst().orElse(null);
    }
    public List<Estudiante> getEstudiantes() {
        List<Estudiante> r = new ArrayList<>();
        for (Usuario u : usuarios) if (u instanceof Estudiante) r.add((Estudiante) u);
        return r;
    }
    public void agregarTarea(String t, String d, String f) { tareas.add(new Tarea(seq++, t, d, f)); }
    public void editarTarea(int id, String t, String d, String f) {
        tareas.stream().filter(x -> x.getId() == id).findFirst().ifPresent(x -> { x.setTitulo(t); x.setDescripcion(d); x.setFechaLimite(f); });
    }
    public List<Tarea> getTareas() { return tareas; }
    public void guardarEntrega(int idT, String cod, String nom, String arc, String com) {
        Entrega ex = buscarEntrega(idT, cod);
        if (ex != null) ex.actualizar(arc);
        else entregas.add(new Entrega(idT, cod, nom, arc));
    }
    public Entrega buscarEntrega(int idT, String cod) {
        return entregas.stream().filter(e -> e.getIdTarea() == idT && e.getCodigoEst().equals(cod)).findFirst().orElse(null);
    }
    public List<Entrega> getEntregasPorTarea(int idT) {
        List<Entrega> r = new ArrayList<>();
        for (Entrega e : entregas) if (e.getIdTarea() == idT) r.add(e);
        return r;
    }
    public void registrarAsistencia(Asistencia a) { asistencias.add(a); }
    public List<Asistencia> getAsistencias() { return asistencias; }
    public List<Asistencia> getAsistenciasPorEstudiante(String cod) {
        List<Asistencia> r = new ArrayList<>();
        for (Asistencia a : asistencias) if (a.getCodigoEst().equals(cod)) r.add(a);
        return r;
    }
}

class VistaSIGA {
    private static final String CSS = "<style>*{box-sizing:border-box;font-family:'Segoe UI',system-ui,sans-serif}" +
        "body{margin:0;background:#ffffff;color:#0f172a}" +
        // Login en Paleta Exclusiva Azul y Blanco
        ".login-bg{min-height:100vh;background:linear-gradient(135deg,#0a2558 0%,#1d4ed8 55%,#3b82f6 100%);display:flex;flex-direction:column;align-items:center;justify-content:center;color:#ffffff;padding:20px}" +
        ".logo-box{display:flex;align-items:center;gap:12px;margin-bottom:16px}.emblem{background:#ffffff;color:#0a2558;font-weight:900;font-size:26px;padding:6px 12px;border-radius:8px;border-bottom:4px solid #60a5fa}" +
        ".login-card{background:#ffffff;color:#0f172a;padding:32px;border-radius:14px;width:100%;max-width:400px;box-shadow:0 16px 36px rgba(10,37,88,.35)}" +
        ".login-card input{width:100%;padding:11px;margin:8px 0 16px;border:1.5px solid #cbd5e1;border-radius:8px;font-size:14px;background:#f8fafc}" +
        ".login-card input:focus{outline:none;border-color:#1d4ed8;background:#ffffff}" +
        ".btn-ingresar{background:#1d4ed8;color:#ffffff;border:none;padding:11px 26px;border-radius:8px;cursor:pointer;font-weight:700;float:right}" +
        ".btn-ingresar:hover{background:#0a2558}" +
        ".verified{background:#ffffff;color:#0a2558;padding:8px 20px;border-radius:20px;margin-top:20px;font-size:12px;font-weight:700}" +
        // Dashboard en Paleta Exclusiva Azul y Blanco
        ".layout{display:flex;min-height:100vh;background:#f8fafc}" +
        ".sidebar{width:245px;background:linear-gradient(180deg,#0a2558 0%,#1e40af 100%);color:#ffffff;flex-shrink:0}" +
        ".sb-brand{padding:18px;font-weight:800;font-size:18px;border-bottom:1px solid rgba(255,255,255,.18);display:flex;align-items:center;gap:8px}" +
        ".profile{text-align:center;padding:22px 14px;border-bottom:1px solid rgba(255,255,255,.18)}" +
        ".avatar{width:64px;height:64px;border-radius:50%;background:#ffffff;color:#0a2558;font-weight:800;font-size:22px;display:flex;align-items:center;justify-content:center;margin:0 auto 10px;border:3px solid #93c5fd}" +
        ".nav a{display:block;padding:12px 18px;color:#dbeafe;text-decoration:none;font-size:13.5px;border-left:4px solid transparent;transition:all .15s}" +
        ".nav a:hover,.nav a.active{background:#ffffff;color:#0a2558;font-weight:700;border-left-color:#3b82f6}" +
        ".main{flex:1;display:flex;flex-direction:column}" +
        ".topbar{background:#ffffff;padding:14px 24px;border-bottom:1px solid #dbeafe;display:flex;justify-content:space-between;align-items:center;font-size:13px;color:#1e3a8a}" +
        ".content{padding:24px;max-width:1180px}.card{background:#ffffff;border:1px solid #e2e8f0;border-radius:12px;padding:22px;box-shadow:0 2px 10px rgba(15,23,42,.04);margin-bottom:20px}" +
        ".tiles{display:grid;grid-template-columns:repeat(4,1fr);gap:14px;margin:20px 0}" +
        ".tile{padding:18px;border-radius:10px;text-align:center;font-weight:700;text-decoration:none;background:#eff6ff;color:#1e3a8a;border:1px solid #bfdbfe}" +
        ".tile:hover{background:#1d4ed8;color:#ffffff}" +
        ".siga-table{width:100%;border-collapse:collapse;font-size:13px}.siga-table th{background:#0a2558;color:#ffffff;padding:11px;text-align:left}" +
        ".siga-table td{padding:11px;border-bottom:1px solid #e2e8f0}" +
        ".task-box{border:1px solid #dbeafe;border-radius:10px;padding:16px;margin-bottom:14px;background:#ffffff}" +
        ".row{display:flex;gap:10px;align-items:center}.row input,textarea,select{width:100%;padding:9px;border:1px solid #cbd5e1;border-radius:6px;margin:4px 0;background:#ffffff}" +
        ".btn-primary{background:#1d4ed8;color:#ffffff;border:none;padding:9px 18px;border-radius:6px;cursor:pointer;font-weight:600;white-space:nowrap}" +
        ".btn-primary:hover{background:#0a2558}" +
        ".btn-outline{background:#ffffff;color:#1d4ed8;border:1.5px solid #1d4ed8;padding:8px 16px;border-radius:6px;cursor:pointer;font-weight:600;white-space:nowrap}" +
        ".btn-outline:hover{background:#eff6ff}" +
        ".pill{display:inline-block;background:#eff6ff;color:#1e40af;border:1px solid #bfdbfe;padding:4px 10px;border-radius:14px;font-size:12px;margin:3px}" +
        ".badge-blue{background:#dbeafe;color:#1e3a8a;padding:4px 9px;border-radius:5px;font-weight:700}" +
        ".badge-outline{background:#ffffff;color:#1d4ed8;border:1px solid #93c5fd;padding:3px 9px;border-radius:5px;font-size:12px;font-weight:600}" +
        ".sub-list{margin-top:10px;font-size:13px}.err{background:#eff6ff;color:#1e3a8a;border:1px solid #93c5fd;padding:10px;border-radius:6px;margin-bottom:12px;font-size:13px;font-weight:600}</style>";

    public static String paginaLogin(String err) {
        return "<!DOCTYPE html><html><head><meta charset='UTF-8'><title>SIGA - EduAndes</title>" + CSS + "</head><body>" +
            "<div class='login-bg'><div class='logo-box'><div class='emblem'>EA</div><div><div style='font-size:28px;font-weight:800;letter-spacing:1px'>EDUANDES</div>" +
            "<div style='font-size:12px;opacity:.9'>Facultad de Ingeniería · <b>SEDE CENTRAL</b></div></div></div>" +
            "<div class='login-card'><div style='margin-bottom:4px;font-size:18px;font-weight:700;color:#0a2558'>Bienvenido al Portal</div>" +
            "<div style='margin-bottom:16px;font-size:13px;color:#64748b'>Ingrese sus credenciales institucionales</div>" +
            (err != null ? "<div class='err'>" + err + "</div>" : "") +
            "<form method='POST' action='/login' autocomplete='off'>" +
            "<label style='font-size:12px;font-weight:700;color:#1e3a8a'>USUARIO</label>" +
            "<input name='user' placeholder='Ingrese su usuario' required autofocus>" +
            "<label style='font-size:12px;font-weight:700;color:#1e3a8a'>CONTRASEÑA</label>" +
            "<input type='password' name='pass' placeholder='Ingrese su contraseña' required>" +
            "<div style='overflow:hidden;margin-top:6px'><span style='font-size:12px;color:#64748b;line-height:36px'>Pregrado · Gestión 2-2026</span>" +
            "<button class='btn-ingresar' type='submit'>Ingresar</button></div></form></div>" +
            "<div style='margin-top:18px;font-weight:800;letter-spacing:2px;font-size:13px'>SIGA · SISTEMA INTEGRADO DE GESTIÓN ACADÉMICA</div>" +
            "<div class='verified'>ACCESO ENCRIPTADO · © 2026 EDUANDES</div></div></body></html>";
    }

    public static String bannerBienvenida(Usuario u, RepositorioAcademico repo) {
        return "<div class='card'><h2 style='margin:0 0 6px;color:#0a2558'>Hola, " + u.getNombre() + "</h2>" +
            "<div style='font-size:19px;color:#334155;font-weight:600'>Bienvenido al <span style='color:#1d4ed8'>Sistema Integrado de Gestión Académica (SIGA)</span></div>" +
            "<p style='color:#64748b;font-size:13px'>El acceso a esta plataforma es personal e intransferible. Seleccione un módulo para administrar sus actividades académicas:</p>" +
            "<div class='tiles'>" +
            "<a class='tile' href='/panel?sec=tareas'>Aula Virtual / Tareas (" + repo.getTareas().size() + ")</a>" +
            "<a class='tile' href='/panel?sec=asistencias'>Control de Asistencias</a>" +
            "<a class='tile' href='/panel?sec=materias'>Materias Inscritas</a>" +
            "<a class='tile' href='/logout'>Cerrar Sesión</a></div></div>";
    }

    public static String shellDashboard(Usuario u, String sec, String cuerpo) {
        String iniciales = u.getNombre().substring(0, 2).toUpperCase();
        return "<!DOCTYPE html><html><head><meta charset='UTF-8'><title>SIGA - Panel Académico</title>" + CSS + "</head><body>" +
            "<div class='layout'><aside class='sidebar'><div class='sb-brand'>EDUANDES <span style='font-size:11px;font-weight:400;opacity:.85'>SIGA</span></div>" +
            "<div class='profile'><div class='avatar'>" + iniciales + "</div><div style='font-size:12px;font-weight:700'>" + u.getNombre().toUpperCase() + "</div>" +
            "<div style='font-size:12px;margin-top:4px;color:#bfdbfe'>ID: <b>" + u.getCodigo() + "</b></div><div style='font-size:10px;opacity:.85;margin-top:2px'>" + u.getRol() + "</div></div>" +
            "<nav class='nav'>" +
            "<a class='" + ("inicio".equals(sec) ? "active" : "") + "' href='/panel?sec=inicio'>Inicio</a>" +
            "<a class='" + ("tareas".equals(sec) ? "active" : "") + "' href='/panel?sec=tareas'>Aula Virtual / Tareas</a>" +
            "<a class='" + ("asistencias".equals(sec) ? "active" : "") + "' href='/panel?sec=asistencias'>Mis Asistencias</a>" +
            (u instanceof Estudiante ? "<a class='" + ("materias".equals(sec) ? "active" : "") + "' href='/panel?sec=materias'>Materias Inscritas</a>" : "") +
            "<a href='/logout'>Salir del Sistema</a></nav></aside>" +
            "<div class='main'><header class='topbar'><div><b>Sede Central</b> &nbsp;|&nbsp; Fecha: " + LocalDate.now() + " &nbsp;|&nbsp; Gestión 2-2026</div>" +
            "<div><b>" + u.getNombre() + "</b> [" + u.getCodigo() + "]</div></header>" +
            "<div class='content'>" + cuerpo + "</div></div></div></body></html>";
    }
}
