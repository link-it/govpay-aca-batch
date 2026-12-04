-- Causale del versamento in chiaro (link-it/govpay-aca-batch#84, link-it/govpay#929).
-- Da eseguire nell'aggiornamento a GovPay 3.10.0, a batch fermo, dopo la patch 3.10.0
-- del core, con l'utente proprietario della vista.
-- Toglie la decodifica base64 della causale da v_versamenti_gpd modificando solo quella
-- espressione nella definizione installata: colonne, join, filtri e permessi aggiunti
-- dall'installazione restano. La colonna mantiene tipo (text) e collation della vista
-- installata, perche' CREATE OR REPLACE VIEW non ne accetta il cambio. Se la vista non
-- esiste o non contiene la decodifica, non la modifica: lo script si puo' rieseguire.
DO $$
DECLARE
    definizione TEXT;
    nuova TEXT;
    collation_colonna NAME;
BEGIN
    IF to_regclass('v_versamenti_gpd') IS NULL THEN
        RAISE NOTICE 'v_versamenti_gpd assente: nessuna modifica';
        RETURN;
    END IF;
    definizione := pg_get_viewdef('v_versamenti_gpd'::regclass);
    SELECT c.collname INTO collation_colonna
      FROM pg_attribute a JOIN pg_collation c ON c.oid = a.attcollation
     WHERE a.attrelid = 'v_versamenti_gpd'::regclass AND a.attname = 'causale_versamento';
    nuova := regexp_replace(definizione,
        'convert_from\(decode\(.*?\)\s+AS\s+causale_versamento\M',
        'versamenti.causale_versamento::text'
            || CASE WHEN collation_colonna IS NULL OR collation_colonna = 'default' THEN ''
                    ELSE ' COLLATE ' || quote_ident(collation_colonna) END
            || ' AS causale_versamento', 'i');
    IF nuova = definizione THEN
        RAISE NOTICE 'v_versamenti_gpd senza decodifica della causale: nessuna modifica';
        RETURN;
    END IF;
    EXECUTE 'CREATE OR REPLACE VIEW v_versamenti_gpd AS ' || nuova;
    RAISE NOTICE 'v_versamenti_gpd aggiornata: causale letta senza decodifica';
END $$;
