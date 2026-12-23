package it.govpay.gpd.mapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import it.govpay.gpd.entity.OpzionePagamentoGpdEntity;
import it.govpay.gpd.entity.PendenzaGpdEntity;
import it.govpay.gpd.entity.PosizioneDebitoriaGpdEntity;
import it.govpay.gpd.repository.OpzionePagamentoGpdRepository;
import it.govpay.gpd.repository.PendenzaGpdRepository;
import it.govpay.gpd.repository.SingoloVersamentoGpdRepository;
import it.govpay.pendenze.model.StatoOpzionePagamento;

@DisplayName("Valutazione delle opzioni prima dell'invio: inviabile, scaduta, incongruente")
class PosizioneDebitoriaGpdMapperValutazioneOpzioniTest {

	private PosizioneDebitoriaGpdMapperImpl mapper;
	private OpzionePagamentoGpdRepository opzioni;
	private PendenzaGpdRepository pendenze;
	private final PosizioneDebitoriaGpdEntity posizione = new PosizioneDebitoriaGpdEntity();

	@BeforeEach
	@SuppressWarnings("unchecked")
	void setUp() {
		this.mapper = new PosizioneDebitoriaGpdMapperImpl();
		SingoloVersamentoGpdRepository singoli = mock(SingoloVersamentoGpdRepository.class);
		when(singoli.findAll(any(org.springframework.data.jpa.domain.Specification.class))).thenReturn(List.of());
		this.opzioni = mock(OpzionePagamentoGpdRepository.class);
		this.pendenze = mock(PendenzaGpdRepository.class);
		this.mapper.setSingoloVersamentoGpdRepository(singoli);
		this.mapper.setOpzionePagamentoGpdRepository(this.opzioni);
		this.mapper.setPendenzaGpdRepository(this.pendenze);
		this.posizione.setId(1L);
		this.posizione.setDescrizione("Posizione di prova");
	}

	private static LocalDateTime giorno(int offsetGiorni) {
		return LocalDateTime.now().plusDays(offsetGiorni);
	}

	private OpzionePagamentoGpdEntity opzione(long id, LocalDateTime inizioValidita, LocalDateTime... scadenzeRate) {
		OpzionePagamentoGpdEntity opzione = new OpzionePagamentoGpdEntity();
		opzione.setId(id);
		opzione.setDataInizioValidita(inizioValidita);
		List<PendenzaGpdEntity> rate = new java.util.ArrayList<>();
		for (LocalDateTime scadenza : scadenzeRate) {
			PendenzaGpdEntity rata = new PendenzaGpdEntity();
			rata.setId(id * 100 + rate.size());
			rata.setImportoTotale(1.0);
			rata.setDataScadenza(scadenza);
			rate.add(rata);
		}
		when(this.pendenze.findByIdOpzionePagamentoOrderByNumeroRataAsc(id)).thenReturn(rate);
		return opzione;
	}

	private void disponibili(OpzionePagamentoGpdEntity... opzioniDisponibili) {
		when(this.opzioni.findByIdDocumentoAndStato(eq(1L), eq(StatoOpzionePagamento.DISPONIBILE))).thenReturn(List.of(opzioniDisponibili));
	}

	private int opzioniNelPayload() throws Exception {
		return this.mapper.mapPaymentOption(this.posizione).size();
	}

	@Test
	@DisplayName("Validita' e rate tutte scadute: scaduta, nel payload nessuna opzione")
	void validitaPassataRateScadute() throws Exception {
		disponibili(opzione(1, giorno(-19), giorno(-10), giorno(-5)));
		assertEquals(0, opzioniNelPayload());
		assertTrue(this.mapper.tutteLeOpzioniDisponibiliScadute(this.posizione));
	}

	@Test
	@DisplayName("Rate tutte scadute con validita' successiva alle scadenze ma passata: scaduta")
	void rateScaduteValiditaDopoLeScadenze() throws Exception {
		disponibili(opzione(1, giorno(-4), giorno(-10), giorno(-5)));
		assertEquals(0, opzioniNelPayload());
		assertTrue(this.mapper.tutteLeOpzioniDisponibiliScadute(this.posizione));
	}

	@Test
	@DisplayName("Rate non scadute con validita' successiva a una scadenza: incongruente")
	void validitaFuturaDopoUnaScadenza() throws Exception {
		disponibili(opzione(1, giorno(5), giorno(2), giorno(10)));
		assertEquals(0, opzioniNelPayload());
		assertFalse(this.mapper.tutteLeOpzioniDisponibiliScadute(this.posizione));
	}

	@Test
	@DisplayName("Una rata scaduta con scadenza prima della validita' e una rata futura: incongruente")
	void rataScadutaIncongruenteERataFutura() throws Exception {
		disponibili(opzione(1, giorno(-4), giorno(-10), giorno(10)));
		assertEquals(0, opzioniNelPayload());
		assertFalse(this.mapper.tutteLeOpzioniDisponibiliScadute(this.posizione));
	}

	@Test
	@DisplayName("Una rata scaduta e una futura, validita' precedente a entrambe: inviabile")
	void rataScadutaERataFuturaCongruenti() throws Exception {
		disponibili(opzione(1, giorno(-19), giorno(-10), giorno(10)));
		assertEquals(1, opzioniNelPayload());
		assertFalse(this.mapper.tutteLeOpzioniDisponibiliScadute(this.posizione));
	}

	@Test
	@DisplayName("Una rata scaduta e una senza scadenza: inviabile")
	void rataScadutaERataSenzaScadenza() throws Exception {
		disponibili(opzione(1, giorno(-19), giorno(-10), null));
		assertEquals(1, opzioniNelPayload());
		assertFalse(this.mapper.tutteLeOpzioniDisponibiliScadute(this.posizione));
	}

	@Test
	@DisplayName("Opzione senza rate: incongruente, mai scaduta")
	void opzioneSenzaRate() throws Exception {
		disponibili(opzione(1, null));
		assertEquals(0, opzioniNelPayload());
		assertFalse(this.mapper.tutteLeOpzioniDisponibiliScadute(this.posizione));
	}

	@Test
	@DisplayName("Nessuna opzione disponibile: non tutte scadute")
	void nessunaOpzioneDisponibile() throws Exception {
		disponibili();
		assertEquals(0, opzioniNelPayload());
		assertFalse(this.mapper.tutteLeOpzioniDisponibiliScadute(this.posizione));
	}

	@Test
	@DisplayName("Due opzioni entrambe scadute: tutte scadute")
	void dueOpzioniScadute() throws Exception {
		disponibili(opzione(1, null, giorno(-10)), opzione(2, giorno(-30), giorno(-3)));
		assertEquals(0, opzioniNelPayload());
		assertTrue(this.mapper.tutteLeOpzioniDisponibiliScadute(this.posizione));
	}

	@Test
	@DisplayName("Un'opzione scaduta e una incongruente: non tutte scadute")
	void unaScadutaUnaIncongruente() throws Exception {
		disponibili(opzione(1, null, giorno(-10)), opzione(2, giorno(5), giorno(2)));
		assertEquals(0, opzioniNelPayload());
		assertFalse(this.mapper.tutteLeOpzioniDisponibiliScadute(this.posizione));
	}

	@Test
	@DisplayName("Un'opzione scaduta e una inviabile: non tutte scadute, nel payload resta l'inviabile")
	void unaScadutaUnaInviabile() throws Exception {
		disponibili(opzione(1, null, giorno(-10)), opzione(2, null, giorno(10)));
		assertEquals(1, opzioniNelPayload());
		assertFalse(this.mapper.tutteLeOpzioniDisponibiliScadute(this.posizione));
	}
}
