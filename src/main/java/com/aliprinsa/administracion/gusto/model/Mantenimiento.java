package main.java.com.aliprinsa.administracion.gusto.model;

import java.time.LocalDate;

/** Los nombres (codigoEquipo, equipo) solo se llenan al LEER; al guardar se usa equipoId. realizadoPor es texto libre. */
public record Mantenimiento(
        Integer id,
        int equipoId, String codigoEquipo, String equipo,
        LocalDate fecha,
        String tipo,
        String descripcion,
        String realizadoPor) {
}