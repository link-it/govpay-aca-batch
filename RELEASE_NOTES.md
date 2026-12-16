# Release Notes

## 2.0.4 — 2026-12-16

Release **di manutenzione** della linea 2.0, per GovPay 3.10.0 o successivo: corregge le segnalazioni SpotBugs/fb-contrib di gravità media. Il comportamento del batch non cambia; nessuna modifica di configurazione, database o Docker.

### Correzioni — qualità del codice (#98)
- Payload degli eventi del GDE e metadati dei transfer convertiti in byte con `StandardCharsets.UTF_8` esplicito (`GdeUtils`, `PaymentPositionModelRequestMapper`). Con Java 21 la codifica predefinita è già UTF-8: il risultato è lo stesso, ma non dipende più dalla JVM.
- `StringBuilder.append` con `char` al posto di stringhe di un carattere (`EventoGdpMapper`, `GdeUtils`, `Utils`).
- `Boolean.TRUE` al posto della costante `true` per i parametri `Boolean` (`GdeService`, `SendPendenzaToGpdProcessor`).
- Liste dei transfer e dei metadati dimensionate in anticipo.
- Nel log della lettura di una posizione lo stato è scritto come stringa, senza assegnare `null` a una variabile enum: il testo del log non cambia.

### Correzioni — test (#98)
- `Boolean.TRUE/FALSE` nei mock di `BatchControllerTest`; tolto da `IuvTest` l'`ObjectMapper` già iniettato dalla classe base; `@MockitoBean` di `GpdApiService` sulla classe in `PrometheusScrapeIntegrationTest`; `SecureRandom` per i numeri avviso di prova.

### Compatibilita'
- Invariati: `govpay-bom` 2.0.6, `govpay-common` 2.0.5, Java 21, Spring Boot 4.
- Richiede GovPay 3.10.0 o successivo, come la 2.0.3. Si aggiorna dalla 2.0.3 sostituendo jar o immagine, senza altri passi.

### Test
Suite completa verde: **137 test**, 0 falliti.

## 2.0.3 — 2026-12-14

Release **di manutenzione** della linea 2.0, per GovPay 3.10.0 o successivo: qualità dei test e della pipeline. Nessuna modifica al codice del batch, alla configurazione, al database o a Docker.

### Correzioni — test (#93, #95, #96)
- API di Spring Batch 6 e Spring 7 deprecate e da rimuovere: `JobLauncherTestUtils.launchJob()` sostituito da `JobOperatorTestUtils.startJob()`; header delle risposte simulate come `HttpHeaders`, per il costruttore di `ResponseEntity` non deprecato.
- Segnalazioni Sonar e SpotBugs dei test: `eq()` inutili nei mock, assertion unite, costanti boolean convertite inutilmente in `Boolean`, `throws Throwable` mai lanciato; le classi anonime `Answer` dei mock sono lambda o riferimenti a metodo.

### Correzioni — pipeline e analisi
- Nei job di build e di verifica del tag le versioni del pom e del plugin OWASP si leggono con `help:evaluate -Doutput`: un errore di Maven ora compare nel log, invece di far fallire il passo senza messaggi.
- `.github/workflows/scripts/analyze_licenses.py`, script di supporto della CI, escluso dall'analisi Sonar (`sonar.exclusions`, #92).

### Configurazione (#91)
- Tolta la password di esempio dalla riga commentata del datasource in `application-dev.properties`. Il profilo `dev` è solo per lo sviluppo: nessun effetto sulle installazioni.

### Compatibilita'
- Invariati: `govpay-bom` 2.0.6, `govpay-common` 2.0.5, Java 21, Spring Boot 4.
- Richiede GovPay 3.10.0 o successivo, come la 2.0.1 e la 2.0.2. Si aggiorna dalla 2.0.2 sostituendo jar o immagine, senza altri passi.

### Test
Suite completa verde: **137 test**, 0 falliti.

## 2.0.2 — 2026-12-12

Release **di manutenzione** della linea 2.0, per GovPay 3.10.0 o successivo: corregge le segnalazioni di SonarCloud del ramo 3.10.x (#88). Nessuna modifica di configurazione, database o Docker.

### Correzioni — transazione del writer (#88)
- `PendenzaWriter.write` ha `@Transactional(rollbackFor = Exception.class)`. Il metodo dichiara `Exception` e senza `rollbackFor` la transazione non veniva annullata sulle eccezioni controllate: ora gli aggiornamenti del chunk vengono annullati.

### Correzioni — fuso orario esplicito (#88)
- "Adesso" è calcolato nel fuso delle date di GovPay, Europe/Rome (nuova costante `Costanti.FUSO_ORARIO`, lo stesso della lettura JDBC di #74): scadenza delle pendenze, soglia temporale della ricerca, istanti degli eventi del GDE.
- La soglia della query del reader usa `java.time` al posto di `Calendar` e `SimpleDateFormat`; la durata del job nel log è calcolata su date con fuso.

### Correzioni — qualità del codice (#88)
- L'errore di mapping di una riga è rilanciato con il numero di riga; lo registra già il listener di lettura.
- Logger e campi mai riassegnati resi `final`; tolto `transient` dai serializzatori delle date, che in Jackson 3 non sono `Serializable`.
- `ClusterIdConfigTest` diviso in `ClusterIdPredefinitoTest` e `ClusterIdConfiguratoTest`: la classe con soli test `@Nested` era segnalata come classe senza test (`java:S2187`).

### Compatibilita'
- Invariati: `govpay-bom` 2.0.6, `govpay-common` 2.0.5, Java 21, Spring Boot 4.
- Richiede GovPay 3.10.0 o successivo, come la 2.0.1.
- Nell'immagine Docker (`TZ=Europe/Rome`) le date non cambiano. Su una JVM con un altro fuso le date usate dal batch diventano coerenti con quelle lette dal database.

### Test
Suite completa verde: **137 test**, 0 falliti.

## 2.0.1 — 2026-12-09

Release **di manutenzione** della linea 2.0, da installare con **GovPay 3.10.0** o successivo: la vista `v_versamenti_gpd` legge la causale del versamento in chiaro, come la salva il core 3.10.0.

### Prima di aggiornare
- **GovPay 3.10.0.** Il core 3.10.0 salva la causale in chiaro e la sua patch converte quelle esistenti (link-it/govpay#929). Nello stesso aggiornamento, a batch fermo e dopo la patch del core, si esegue `sql/<database>/patch/3.10.0.sql` di `sql.zip`: elimina `v_versamenti_gpd` e la ricrea senza decodifica. Filtri aggiunti alla vista e permessi dati su di essa vanno riapplicati dopo lo script. Con un core precedente la 3.10.0 il batch invierebbe a GPD la causale ancora codificata.
- **Tabelle Spring Batch.** I metadati delle esecuzioni sono ora salvati su database. Le tabelle si creano con `sql/spring-batch/schema-<database>.sql` di `sql.zip`, oppure le crea l'immagine Docker all'avvio. Possono esistere già se nello stesso database girano altri batch GovPay.
- **Docker, `GOVPAY_ACA_BATCH_USA_CRON`.** Il significato era invertito ed è allineato agli altri batch: se non impostata il container resta attivo con lo scheduler interno; con `true` esegue il job una volta e termina. Chi usava l'esecuzione singola deve impostare `true`, chi impostava `true` per lo scheduler deve toglierla.
- **Docker, timeout del pool.** `SPRING_DATASOURCE_HIKARI_CONNECTION_TIMEOUT` diventa `SPRING_DATASOURCE_HIKARI_CONNECTIONTIMEOUT`: con il vecchio nome l'avvio fallisce ("The configuration of the pool is sealed once started").
- **Proprietà sulle pendenze rifiutate con 403.** `it.govpay.gpd.batch.policy.reinvio.403.enabled` diventa `it.govpay.gpd.batch.policy.scarta.403.enabled`, con lo stesso significato e lo stesso default. Il vecchio nome è ancora letto, con un avviso nel log.
- **Soglia delle esecuzioni bloccate.** `it.govpay.gpd.batch.stale-threshold-minutes` diventa `govpay.batch.stale-threshold-minutes` (`GOVPAY_BATCH_STALETHRESHOLDMINUTES`), il nome comune a tutti i batch. Il vecchio nome non è più letto: chi lo aveva impostato torna al default di 120 minuti senza avvisi.
- **Cluster-id.** Fuori dal container, se `it.govpay.gpd.batch.clusterId` non è impostata, si usa il nome dell'host invece della costante `GovPay-ACA-Batch`, uguale su tutti i nodi. Nel container non cambia nulla.
- **Variabili rimosse dal Dockerfile.** `IT_GOVPAY_GPD_BATCH_JOBS_..._SPEDIZIONEPENDENZA_STEP_CHUNK_SIZE`, `IT_GOVPAY_GPD_BATCH_DBREADER_SOGLIA_TEMPORALE_...`, `LOGGING_DIRECTORYPATH` e `LOGGING_FILEPREFIX` non erano lette da nessuno; le variabili giuste sono nel README.

### Batch
- **Causale in chiaro** (#84, link-it/govpay#929): `v_versamenti_gpd` legge `versamenti.causale_versamento` senza decodifica base64 in tutti i dialetti. Nuovo script `patch/3.10.0.sql` per le viste già installate.
- **Viste HSQL** (#81): la vista non usa più la funzione `DECRYPT`, che HSQLDB non ha.
- **Data di pubblicazione futura** (#65, link-it/govpay#914): una pendenza con data di pubblicazione futura è inviata a GPD solo da quella data.
- **Date JDBC in ora Europe/Rome** (#74), secondo la convenzione dei componenti GovPay.
- **Isolamento `READ_COMMITTED`** del pool, come il core (#73). Prima valeva il default del database, `REPEATABLE-READ` su MySQL.
- **Metadati Spring Batch su database**, tramite `govpay-common`. Diventano effettivi il blocco delle esecuzioni concorrenti tra nodi, la soglia `govpay.batch.stale-threshold-minutes` e gli endpoint di console. Le righe crescono a ogni esecuzione: lo svecchiamento è `spring-batch-cleanup.sh -d <data>`, in `/opt/sql/cleanup` dell'immagine e in `sql.zip`.
- **Nuova proprietà `govpay.batch.enabled`** (default `true`, `GOVPAY_BATCH_ENABLED` nel container): con `false` lo scheduler interno non avvia il job, mentre `/run` e il profilo `cron` restano disponibili.
- **Avvio dei job da `govpay-common`** (#45): runner cron e schedulato e controllo delle esecuzioni concorrenti usano le classi comuni; il `PreventConcurrentJobLauncher` locale è stato rimosso.

### API REST
- **`GET /api/batch/executions`** rispondeva 500: mancavano le entity dei metadati Spring Batch di `govpay-common`.
- **Informazioni del batch** allineate agli altri batch, con nome e descrizione del componente.

### Monitoraggio e log
- **Metriche delle esecuzioni** (#44): serie `govpay_batch_*` su `/actuator/prometheus`, con il tag del nodo. Il README ha l'esempio di configurazione di Prometheus.
- **Transaction ID e Correlation ID** in ogni riga di log, anche nei thread delle partizioni. Il correlation id di un avvio via REST è quello della richiesta.
- **Livelli di log modificabili a runtime** dalla riga `log_level` della tabella `configurazione`, condivisa con gli altri componenti.

### Database e Docker
- **SQL Server** nell'immagine Docker (`GOVPAY_DB_TYPE=sqlserver`). Le tabelle Spring Batch si creano in minuscolo, come negli altri batch.
- **Schemi Spring Batch originali**, presi da `spring-batch-core` e allineati alla sua versione. Su SQL Server usano `NVARCHAR`.
- **Un solo `sql.zip`** alimenta l'immagine di sviluppo, la release e l'immagine di produzione.
- **Init del database nell'immagine.** Le viste del batch si creano anche quando le tabelle Spring Batch esistono già, create da un altro batch: prima non venivano mai create. Su Oracle il controllo non trovava le tabelle e rieseguiva lo schema a ogni avvio.
- **`Dockerfile.github`**: il download di `sql.zip` fallisce subito con un messaggio chiaro se l'asset manca (#50).
- **Profilo war**: il war si costruisce con il layout WAR ed è di nuovo installabile su un application server.
- **Runtime JDK 25** nelle immagini (`eclipse-temurin:25-jre-alpine`). La compilazione resta Java 21.

### Dipendenze e sicurezza
- **Password del database fuori dai log.** L'entrypoint dell'immagine, con `set -x`, scriveva la password nel log di debug; l'init del database lasciava nel container il file rc di SqlTool con la password. Entrambi corretti.
- `govpay-bom` **2.0.6** (Spring Boot 4.1.3, Spring Framework 7.0.11, Spring Security 7.1.3, Hibernate 7.4.17, Logback 1.6.8) e `govpay-common` **2.0.5**.
- Logback 1.6.x corregge CVE-2026-19880. Il batch non era esposto, perché non usa `SiftingAppender`.
- Soppressioni OWASP per CVE-2026-14683 e CVE-2026-14686 (HdrHistogram 2.2.2): nessuna versione corretta pubblicata, CVSS 3.3 con accesso locale.
- L'analizzatore OSS Index di OWASP dependency-check è disattivato dal bom: l'analisi usa il database NVD.
- Per compilare serve Maven 3.8.1 o successivo.

### Pipeline
- Scansione dell'immagine Docker con Trivy e Grype (#53): Trivy blocca la pubblicazione su vulnerabilità CRITICAL o HIGH con correzione disponibile, Grype produce solo il report. I report sono allegati alla release.
- Versioni SNAPSHOT sui rami e immagine Docker di sviluppo `docker-dev`, per i test di integrazione prima del rilascio (#49).
- Caricamento dell'SBOM su Dependency-Track.
- `sonarqube-scan-action` alla v8.
- Le release usano il token del workflow: i report della scansione dell'immagine sono allegati alla release e l'immagine Docker viene pubblicata.

### Test
Suite completa verde: **137 test**, 0 falliti.

## 2.0.0 — 2026-07-11

Release **major**: migrazione a Spring Boot 4.x / Spring Framework 7.x (Spring Batch 6) e passaggio completo a Jackson 3, con allineamento alla milestone 2.0.0 delle librerie GovPay.

### Aggiornamenti dipendenze
- `govpay-bom` aggiornato a **2.0.1** (parent BOM).
- `govpay-common` aggiornato a **2.0.0**.
- Versione del progetto portata a **2.0.0**.

### Migrazione a Spring Boot 4.x / Spring Framework 7.x (Spring Batch 6)
- Nuovi package di Spring Batch 6 per `Job`, `Step`, `JobExecution`, `StepExecution`, i listener, `Chunk`, `ItemReader/Processor/Writer` e `JdbcCursorItemReader` (`*.job`, `*.step`, `*.listener`, `*.infrastructure.item`).
- `JobParametersInvalidException` → `InvalidJobParametersException` (package `*.job.parameters`); eccezioni di lancio spostate in `*.launch`.
- Rimosso `JobExplorer` (soppresso in Batch 6): `BatchController`, `BatchInfraConfig` e `PreventConcurrentJobLauncher` usano ora `JobRepository` (`findRunningJobExecutions`/`getJobInstances`/`getJobExecutions`); `JobConcurrencyService` di `govpay-common` 2.0 iniettato col solo `JobRepository`.
- Passaggio da `JobLauncher` a `JobOperator` (`jobOperator.start`) nei runner cron/schedulato e in `JobExecutionHelper`.
- `JobParameters`/`JobParameter` ora record: `getParameter(...).value()` al posto di `getParameters().get(...).getValue()`.
- `JdbcCursorItemReader` e `AsyncItemProcessor`/`AsyncItemWriter` privi del costruttore vuoto: delega e `dataSource`/query/`rowMapper` passati al costruttore.
- `@EntityScan` spostato in `org.springframework.boot.persistence.autoconfigure`.

### Migrazione a Jackson 3 (rimozione di Jackson 2)
- Rimosso Jackson 2 dal classpath: restano solo le annotazioni `com.fasterxml.jackson.annotation` (condivise e richieste anche da Jackson 3).
- Client GPD generato via OpenAPI con `useJackson3=true`, `useSpringBoot4=true` e `openApiNullable=false`: il databind generato usa `tools.jackson`.
- `OffsetDateTimeSerializer`/`Deserializer` portati alle API Jackson 3 (`StdScalarSerializer`/`StdScalarDeserializer`, `SerializationContext`, `currentToken()`/`getString()`).
- `RestTemplateConfig`, `WebConfig` e `ObjectMapperUtils` (test) ricostruiti via `JsonMapper.builder()` (feature enum in `EnumFeature`, feature date in `DateTimeFeature`).
- `GpdApiService`: `MappingJackson2HttpMessageConverter` → `JacksonJsonHttpMessageConverter` (Spring 7 / Jackson 3).
- `GdeService`/`GdeUtils`, `EventoGdpMapper`, `SendPendenzaToGpdProcessor` e `PaymentPositionModelRequestMapper` su `tools.jackson.databind.ObjectMapper`; gli errori di (de)serializzazione, ora unchecked (`JacksonException`), riportati a `IOException` dove necessario.
- `WebConfig` espone il bean `gpdObjectMapper` (iniettato con `@Qualifier`), mentre `GdeService` continua a usare l'`ObjectMapper` autoconfigurato (`@Primary`), preservando la semantica precedente.
- Rimosse le dipendenze `jackson-datatype-jsr310` e `org.openapitools:jackson-databind-nullable`.

### Pipeline
- **Refresh cache OWASP/NVD**: workflow `refresh-owasp-db` irrobustito (retry/delay/preflight NVD configurabili, versione del plugin OWASP letta dal `pom.xml` e inclusa nella chiave di cache, URL di download aggiornato alla org `dependency-check/DependencyCheck`).
- **Allineamento chiave cache in `maven.yml`**: la pipeline principale usa la stessa chiave versionata del workflow di refresh, così il `cache-hit` esatto attiva `-DautoUpdate=false` e la cache è isolata per versione del plugin.
- Aggiornata l'action Sonar a `sonarqube-scan-action@v5`.

### Test
- Aggiornati import e costruzione di `JobExecution`/`JobInstance` alle firme di Spring Batch 6; mock di `JobOperator`/`JobRepository` al posto di `JobLauncher`/`JobExplorer`.
- Test allineati a Jackson 3 (`JsonMapper.builder()`, iniezione qualificata di `gpdObjectMapper`). Suite completa verde (142 test).

### Compatibilità
**Release major con breaking change**: richiede la linea GovPay 2.0.x (`govpay-bom` 2.0.1, `govpay-common` 2.0.0) e il runtime Spring Boot 4 / Spring Framework 7. Non è un aggiornamento drop-in rispetto alla 1.2.x.

## 1.2.3 — 2026-05-12

Release di manutenzione: aggiornamento dipendenze GovPay, potenziamento della pipeline di build/release e pulizia della configurazione di logging.

### Aggiornamenti dipendenze
- `govpay-bom` aggiornato a **1.1.3** (parent BOM).
- `govpay-common` aggiornato a **1.1.2**.

### Pipeline
- **SBOM CycloneDX**: aggiunto job `sbom` che genera l'SBOM aggregato (formati `json` + `xml`, schema 1.6) tramite `cyclonedx-maven-plugin` 2.9.1. Eseguito su push su `main`/tag o su richiesta esplicita (`vars.FORCE_SBOM_JOB`); disattivabile con `vars.DISABLE_SBOM_JOB`. L'SBOM viene incluso nel ZIP `release-reports` sotto `reports/sbom/`.
- **OSV Scanner**: aggiunto job `osv-scan` (Google OSV Scanner) eseguito su `main`/tag con fallimento bloccante. Il report SARIF è incluso nel ZIP `release-reports` sotto `reports/osv/`.
- **Cache OWASP Dependency-Check**: chiave basata sulla data e flag `NOUPDATE_FLAG` per saltare l'aggiornamento NVD quando la cache è della stessa giornata.
- **Workflow `refresh-owasp-db`**: aggiornamento notturno della cache NVD per ridurre la latenza dei job di build.
- **Reports ZIP unico**: tutti i report (OWASP, JaCoCo, OSV, licenze, SBOM) collezionati in `release-reports-<tag>.zip` allegato alla GitHub Release.
- **Bump action GitHub**: `actions/checkout` v6, `actions/setup-java` v5, `actions/cache` v5, `actions/upload-artifact` e `actions/download-artifact` v7.
- **Allineamento alla pipeline di `govpay-fdr-batch`**: rimosso `-P jar` dal comando di build (il profilo `jar` resta attivo by default), aggiunti separatori di sezione nel workflow.
- **Step "Zip SQL files"**: aggiunto `mkdir -p target` per evitare il fallimento sul runner di release dove non viene eseguito `mvn install` (allineamento a `govpay-iban-batch`).

### Codice
- `GdeService`: implementato il nuovo metodo astratto `getConfigurazioneComponente(ComponenteEvento, Giornale)` introdotto da `AbstractGdeService` in `govpay-common` 1.1.2; risolve la `GdeInterfaccia` per il componente a partire dal `Giornale` di configurazione.
- `BatchController`: corretto il path dell'endpoint di esecuzione batch.

### Logging (Issue #41)
- Rimosso `src/main/resources/logback.xml` dal classpath: veniva impacchettato nel JAR e auto-rilevato da Logback all'avvio, sovrascrivendo qualunque configurazione esterna di runtime. La gestione del logging è ora demandata al runtime (variabili d'ambiente come `LOGGING_LEVEL_*`, profili dedicati, configurazione esterna).
- Il file conteneva inoltre attributi/elementi di Log4j2 (`<configuration status="WARN" monitorInterval="30">`, tag `<Property>` in PascalCase) silenziosamente ignorati da Logback.
- I livelli di default precedentemente definiti nello `logback.xml` sono stati spostati sul profilo `dev` tramite proprietà `logging.level.*` in `application-dev.properties` per parità di comportamento durante lo sviluppo.

### Database
- Aggiunti script SQL di svecchiamento delle tabelle Spring Batch per tutti i database supportati (PostgreSQL, MySQL, Oracle, SQL Server, HSQLDB).

### Test
- Rinominata l'`@Entity(name = "TestApplicazioneEntity")` del test `ApplicazioneEntity` per evitare la collisione con la nuova `it.govpay.common.entity.ApplicazioneEntity` introdotta da `govpay-common` 1.1.2.
- Aggiunti test parametrici per `GdeService#getConfigurazioneComponente`: coprono i null check, gli 8 branch gestiti dello switch (`API_PAGOPA`, `API_ENTE`, `API_PAGAMENTO`, `API_RAGIONERIA`, `API_BACKOFFICE`, `API_PENDENZE`, `API_BACKEND_IO`, `API_MAGGIOLI_JPPA`) e il default branch.

### Compatibilità
Nessuna breaking change. Aggiornamento drop-in rispetto alla 1.2.2.
