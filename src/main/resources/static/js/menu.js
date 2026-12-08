/*
 * Menú desplegable de la barra ("Viviendas ▾"): es un <details>, así que funciona sin JavaScript;
 * aquí solo se cierra al hacer clic afuera o con Esc.
 */
(function () {
    'use strict';

    function cerrar(excepto) {
        document.querySelectorAll('details.desplegable[open]').forEach(function (d) {
            if (d !== excepto) {
                d.open = false;
            }
        });
    }

    document.addEventListener('click', function (e) {
        cerrar(e.target.closest('details.desplegable'));
    });
    document.addEventListener('keydown', function (e) {
        if (e.key === 'Escape') {
            cerrar(null);
        }
    });
})();
