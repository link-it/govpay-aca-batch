-- Causale del versamento in chiaro (link-it/govpay-aca-batch#84, link-it/govpay#929).
-- Da eseguire nell'aggiornamento a GovPay 3.10.0, a batch fermo, dopo la patch 3.10.0
-- del core, con l'utente proprietario della vista (SET SERVEROUTPUT ON per l'esito).
-- Toglie la decodifica base64 della causale da v_versamenti_gpd modificando solo quella
-- espressione nella definizione installata: colonne, join, filtri e permessi aggiunti
-- dall'installazione restano. Se la vista non esiste o non contiene la decodifica, non
-- la modifica: lo script si puo' rieseguire.
DECLARE
    definizione VARCHAR2(32767);
    nuova VARCHAR2(32767);
BEGIN
    SELECT text INTO definizione FROM user_views WHERE view_name = 'V_VERSAMENTI_GPD';
    nuova := REGEXP_REPLACE(definizione,
        'CASE\s+WHEN\s+versamenti\.causale_versamento\s+IS\s+NOT\s+NULL\s+THEN\s+UTL_RAW\.CAST_TO_VARCHAR2\(.*?END\s+AS\s+causale_versamento',
        'versamenti.causale_versamento AS causale_versamento', 1, 1, 'in');
    IF nuova = definizione THEN
        DBMS_OUTPUT.PUT_LINE('v_versamenti_gpd senza decodifica della causale: nessuna modifica');
    ELSE
        EXECUTE IMMEDIATE 'CREATE OR REPLACE VIEW v_versamenti_gpd AS ' || nuova;
        DBMS_OUTPUT.PUT_LINE('v_versamenti_gpd aggiornata: causale letta senza decodifica');
    END IF;
EXCEPTION
    WHEN NO_DATA_FOUND THEN
        DBMS_OUTPUT.PUT_LINE('v_versamenti_gpd assente: nessuna modifica');
END;
/
