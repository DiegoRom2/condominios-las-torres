package mx.unam.aragon.tsp.lastorres.condominios.core.services;

import mx.unam.aragon.tsp.lastorres.condominios.helpers.Consulta;

/**
 * Contrato para la generación de reportes descargables en PDF y Excel (.xlsx).
 * La consulta trae el orden y los filtros que la persona eligió en la tabla, para exportar lo mismo que ve.
 */
public interface IReporteService {

    /** Genera la bitácora de accesos en formato PDF. */
    byte[] generarBitacoraPdf(boolean soloDentro, Consulta consulta);

    /** Genera la bitácora de accesos en formato Excel (.xlsx). */
    byte[] generarBitacoraExcel(boolean soloDentro, Consulta consulta);

    /** Genera el catálogo de visitantes autorizados en formato PDF. */
    byte[] generarVisitantesPdf(Consulta consulta);

    /** Genera el catálogo de visitantes autorizados en formato Excel (.xlsx). */
    byte[] generarVisitantesExcel(Consulta consulta);
}
