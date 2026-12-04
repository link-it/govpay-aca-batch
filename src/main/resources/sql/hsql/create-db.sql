-- La causale e' '01 ' || base64(UTF-8), come la scrive Versamento.CausaleSemplice
-- del core: la vista la decodifica come negli altri dialetti (issue #81).
-- HSQLDB decodifica il base64 ma non converte byte UTF-8 in testo: lo fa la query
-- ricorsiva 'decodifica', un carattere per passo, sulla rappresentazione
-- esadecimale dei byte. Un byte che non puo' aprire un carattere diventa U+FFFD;
-- i caratteri oltre U+FFFF si compongono come coppia surrogata, perche' CHAR()
-- tiene solo i 16 bit bassi del codice. La validita' del base64 si controlla
-- prima, perche' la decodifica di un testo non valido interromperebbe la query:
-- una causale assente o non decodificabile e' NULL.
-- E' una query e non una funzione perche' il corpo BEGIN ... END di una routine
-- non sopravvive a un esecutore che divide lo script a ogni ';'.
CREATE VIEW v_versamenti_gpd AS
WITH RECURSIVE decodifica (id, h, pos, testo) AS (
    SELECT v.id, LOWER(RAWTOHEX(FROM_BASE64(SUBSTRING(v.causale_versamento, 4)))), 1, CAST('' AS VARCHAR(1024))
      FROM versamenti v
     WHERE SUBSTRING(v.causale_versamento, 1, 3) = '01 '
       AND REGEXP_MATCHES(SUBSTRING(v.causale_versamento, 4), '[A-Za-z0-9+/]+={0,2}')
       AND MOD(CHAR_LENGTH(SUBSTRING(v.causale_versamento, 4)), 4) = 0
    UNION ALL
    SELECT id, h,
           pos + 2 * CASE WHEN ((POSITION(SUBSTRING(h, pos, 1) IN '0123456789abcdef') - 1) * 16 + POSITION(SUBSTRING(h, pos + 1, 1) IN '0123456789abcdef') - 1) < 192 THEN 1
                       WHEN ((POSITION(SUBSTRING(h, pos, 1) IN '0123456789abcdef') - 1) * 16 + POSITION(SUBSTRING(h, pos + 1, 1) IN '0123456789abcdef') - 1) >= 240 THEN 4
                       WHEN ((POSITION(SUBSTRING(h, pos, 1) IN '0123456789abcdef') - 1) * 16 + POSITION(SUBSTRING(h, pos + 1, 1) IN '0123456789abcdef') - 1) >= 224 THEN 3
                       ELSE 2 END,
           testo || CASE WHEN ((POSITION(SUBSTRING(h, pos, 1) IN '0123456789abcdef') - 1) * 16 + POSITION(SUBSTRING(h, pos + 1, 1) IN '0123456789abcdef') - 1) < 128 THEN CHAR(((POSITION(SUBSTRING(h, pos, 1) IN '0123456789abcdef') - 1) * 16 + POSITION(SUBSTRING(h, pos + 1, 1) IN '0123456789abcdef') - 1))
                       WHEN ((POSITION(SUBSTRING(h, pos, 1) IN '0123456789abcdef') - 1) * 16 + POSITION(SUBSTRING(h, pos + 1, 1) IN '0123456789abcdef') - 1) < 192 THEN CHAR(65533)
                       WHEN ((POSITION(SUBSTRING(h, pos, 1) IN '0123456789abcdef') - 1) * 16 + POSITION(SUBSTRING(h, pos + 1, 1) IN '0123456789abcdef') - 1) >= 240 THEN CHAR(55232 + (((POSITION(SUBSTRING(h, pos, 1) IN '0123456789abcdef') - 1) * 16 + POSITION(SUBSTRING(h, pos + 1, 1) IN '0123456789abcdef') - 1) - 240) * 256 + (((POSITION(SUBSTRING(h, pos + 2, 1) IN '0123456789abcdef') - 1) * 16 + POSITION(SUBSTRING(h, pos + 2 + 1, 1) IN '0123456789abcdef') - 1) - 128) * 4 + (((POSITION(SUBSTRING(h, pos + 4, 1) IN '0123456789abcdef') - 1) * 16 + POSITION(SUBSTRING(h, pos + 4 + 1, 1) IN '0123456789abcdef') - 1) - 128) / 16)
                                            || CHAR(56320 + MOD(((POSITION(SUBSTRING(h, pos + 4, 1) IN '0123456789abcdef') - 1) * 16 + POSITION(SUBSTRING(h, pos + 4 + 1, 1) IN '0123456789abcdef') - 1) - 128, 16) * 64 + ((POSITION(SUBSTRING(h, pos + 6, 1) IN '0123456789abcdef') - 1) * 16 + POSITION(SUBSTRING(h, pos + 6 + 1, 1) IN '0123456789abcdef') - 1) - 128)
                       WHEN ((POSITION(SUBSTRING(h, pos, 1) IN '0123456789abcdef') - 1) * 16 + POSITION(SUBSTRING(h, pos + 1, 1) IN '0123456789abcdef') - 1) >= 224 THEN CHAR((((POSITION(SUBSTRING(h, pos, 1) IN '0123456789abcdef') - 1) * 16 + POSITION(SUBSTRING(h, pos + 1, 1) IN '0123456789abcdef') - 1) - 224) * 4096 + (((POSITION(SUBSTRING(h, pos + 2, 1) IN '0123456789abcdef') - 1) * 16 + POSITION(SUBSTRING(h, pos + 2 + 1, 1) IN '0123456789abcdef') - 1) - 128) * 64 + ((POSITION(SUBSTRING(h, pos + 4, 1) IN '0123456789abcdef') - 1) * 16 + POSITION(SUBSTRING(h, pos + 4 + 1, 1) IN '0123456789abcdef') - 1) - 128)
                       ELSE CHAR((((POSITION(SUBSTRING(h, pos, 1) IN '0123456789abcdef') - 1) * 16 + POSITION(SUBSTRING(h, pos + 1, 1) IN '0123456789abcdef') - 1) - 192) * 64 + ((POSITION(SUBSTRING(h, pos + 2, 1) IN '0123456789abcdef') - 1) * 16 + POSITION(SUBSTRING(h, pos + 2 + 1, 1) IN '0123456789abcdef') - 1) - 128) END
      FROM decodifica
     WHERE pos < CHAR_LENGTH(h)
)
SELECT versamenti.id,
    versamenti.cod_versamento_ente,
    versamenti.importo_totale,
    versamenti.stato_versamento,
    versamenti.data_validita,
    versamenti.data_scadenza,
    causali.testo AS causale_versamento,
    versamenti.debitore_identificativo,
    versamenti.debitore_tipo,
    versamenti.debitore_anagrafica,
    versamenti.debitore_indirizzo,
	versamenti.debitore_civico,
	versamenti.debitore_cap,
	versamenti.debitore_localita,
	versamenti.debitore_provincia,
	versamenti.debitore_nazione,
	versamenti.debitore_email,
	versamenti.debitore_telefono,
	versamenti.debitore_cellulare,
	versamenti.debitore_fax,
    versamenti.iuv_versamento,
    versamenti.numero_avviso,
    versamenti.cod_rata,
    applicazioni.cod_applicazione AS cod_applicazione,
    domini.cod_dominio AS cod_dominio,
    domini.ragione_sociale AS ragione_sociale_dominio,
    uo.cod_uo AS cod_uo,
    uo.uo_denominazione AS uo_denominazione,
    versamenti.data_ultima_modifica_aca,
    versamenti.data_ultima_comunicazione_aca
    FROM versamenti 
	JOIN domini ON versamenti.id_dominio = domini.id 
	JOIN applicazioni ON versamenti.id_applicazione = applicazioni.id
	LEFT JOIN uo ON versamenti.id_uo = uo.id
	LEFT JOIN (SELECT id, testo FROM decodifica WHERE pos >= CHAR_LENGTH(h)) causali ON causali.id = versamenti.id
    WHERE versamenti.id_opzione_pagamento IS NULL;
    
    
CREATE VIEW v_sng_versamenti_gpd AS
SELECT
    sv.id AS sv_id,
    sv.id_versamento,
    d.cod_dominio,
    sv.cod_singolo_versamento_ente,
    sv.importo_singolo_versamento,
    sv.indice_dati,
    sv.descrizione AS sv_descrizione,
    sv.descrizione_causale_rpt,
    sv.metadata,
    sv.tipo_bollo,
    sv.hash_documento,
    sv.provincia_residenza,
    sv.tipo_contabilita AS sv_tipo_contabilita,
    sv.codice_contabilita AS sv_codice_contabilita,
    t.tipo_contabilita AS trb_tipo_contabilita,
    t.codice_contabilita AS trb_codice_contabilita,
    tt.tipo_contabilita AS tipo_trb_tipo_contabilita,
    tt.cod_contabilita AS tipo_trb_cod_contabilita,
    ia.cod_iban AS sv_iban_accredito,
    ia.postale AS sv_iban_accr_postale,
    ia_ap.cod_iban AS sv_iban_appoggio,
    ia_ap.postale AS sv_iban_app_postale,
    ia_tr.cod_iban AS trb_iban_accredito,
    ia_tr.postale AS trb_iban_accr_postale,
    ia_tr_ap.cod_iban AS trb_iban_appoggio,
    ia_tr_ap.postale AS trb_iban_app_postale
FROM
    singoli_versamenti sv
    LEFT JOIN tributi t ON sv.id_tributo = t.id
    LEFT JOIN tipi_tributo tt ON t.id_tipo_tributo = tt.id
    LEFT JOIN iban_accredito ia ON sv.id_iban_accredito = ia.id
    LEFT JOIN iban_accredito ia_ap ON sv.id_iban_appoggio = ia_ap.id
    LEFT JOIN iban_accredito ia_tr ON t.id_iban_accredito = ia_tr.id
    LEFT JOIN iban_accredito ia_tr_ap ON t.id_iban_appoggio = ia_tr_ap.id
    LEFT JOIN domini d ON sv.id_dominio = d.id;
    
    

-- Posizione debitoria (documenti) gestita col modello v3 di govpay-common-pendenze:
-- una riga per posizione. Il debitore non e' sulla posizione ma su ogni opzione
-- (v_opzioni_pagamento_gpd): una posizione ha uno o piu' debitori, ciascuno con le
-- proprie opzioni. Le posizioni con data di pubblicazione futura non sono selezionate.
CREATE VIEW v_posizioni_debitorie_gpd AS
SELECT documenti.id,
    documenti.cod_documento,
    documenti.descrizione,
    documenti.data_pubblicazione,
    applicazioni.cod_applicazione AS cod_applicazione,
    domini.cod_dominio AS cod_dominio,
    domini.ragione_sociale AS ragione_sociale_dominio,
    uo.cod_uo AS cod_uo,
    uo.uo_denominazione AS uo_denominazione,
    (SELECT COUNT(*) FROM opzioni_pagamento op JOIN pd_debitori pdd ON op.id_pd_debitore = pdd.id WHERE pdd.id_documento = documenti.id AND op.stato = 'DISPONIBILE') AS num_opzioni_disponibili,
    (SELECT COUNT(*) FROM opzioni_pagamento op JOIN pd_debitori pdd ON op.id_pd_debitore = pdd.id WHERE pdd.id_documento = documenti.id AND op.stato = 'ATTIVATA') AS num_opzioni_attivate,
    (SELECT COUNT(*) FROM opzioni_pagamento op JOIN pd_debitori pdd ON op.id_pd_debitore = pdd.id WHERE pdd.id_documento = documenti.id AND op.stato = 'ANNULLATA') AS num_opzioni_annullate,
    (SELECT COUNT(*) FROM pd_debitori pdd WHERE pdd.id_documento = documenti.id AND pdd.data_rimozione IS NOT NULL AND documenti.data_ultima_comunicazione_aca IS NOT NULL AND pdd.data_rimozione > documenti.data_ultima_comunicazione_aca) AS num_debitori_da_ritirare,
    documenti.data_ultima_modifica_aca,
    documenti.data_ultima_comunicazione_aca
    FROM documenti
	JOIN domini ON documenti.id_dominio = domini.id
	JOIN applicazioni ON documenti.id_applicazione = applicazioni.id
	LEFT JOIN uo ON documenti.id_unita_operativa = uo.id
    WHERE EXISTS (SELECT 1 FROM opzioni_pagamento op JOIN pd_debitori pdd ON op.id_pd_debitore = pdd.id WHERE pdd.id_documento = documenti.id)
      AND (documenti.data_pubblicazione IS NULL OR documenti.data_pubblicazione <= CURRENT_DATE);


-- Opzioni di pagamento (PaymentOptionModelV3)
CREATE VIEW v_opzioni_pagamento_gpd AS
SELECT op.id,
    pdd.id_documento,
    op.id_pd_debitore,
    op.tipologia,
    op.giorni,
    op.stato,
    op.data_inizio_validita,
    op.data_scadenza,
    d.tipo AS debitore_tipo,
    d.identificativo AS debitore_identificativo,
    d.anagrafica AS debitore_anagrafica,
    d.indirizzo AS debitore_indirizzo,
    d.civico AS debitore_civico,
    d.cap AS debitore_cap,
    d.localita AS debitore_localita,
    d.provincia AS debitore_provincia,
    d.nazione AS debitore_nazione,
    d.email AS debitore_email
    FROM opzioni_pagamento op
	JOIN pd_debitori pdd ON op.id_pd_debitore = pdd.id
	JOIN debitori d ON pdd.id_debitore = d.id;


-- Pendenze come rate dell'opzione (InstallmentModel)
CREATE VIEW v_pendenze_gpd AS
SELECT versamenti.id,
    versamenti.id_opzione_pagamento,
    pd_debitori.id_documento,
    versamenti.cod_versamento_ente,
    versamenti.numero_rata,
    versamenti.importo_totale,
    versamenti.stato_versamento,
    versamenti.data_validita,
    versamenti.data_scadenza,
    versamenti.iuv_versamento,
    versamenti.numero_avviso,
    versamenti.causale_versamento,
    versamenti.data_ultima_modifica_aca,
    versamenti.data_ultima_comunicazione_aca
    FROM versamenti
	JOIN opzioni_pagamento ON versamenti.id_opzione_pagamento = opzioni_pagamento.id
	JOIN pd_debitori ON opzioni_pagamento.id_pd_debitore = pd_debitori.id;

-- Indice per la query di selezione del batch
CREATE INDEX idx_doc_data_modifica_aca ON documenti (data_ultima_modifica_aca);
