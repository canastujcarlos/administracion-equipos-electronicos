package main.java.com.aliprinsa.administracion.gusto.model;

/** Persona registrada en la empresa; puede tener cuenta de acceso o no. */
public record Empleado(int id, String nombres, String apellidos, String correo, int departamentoId) {
    @Override public String toString() { return nombres + " " + apellidos; }
}