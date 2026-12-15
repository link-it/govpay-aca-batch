package it.govpay.gpd.gde.service;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.module.SimpleModule;

import it.govpay.common.client.gde.HttpDataHolder;
import it.govpay.common.configurazione.model.GdeInterfaccia;
import it.govpay.common.configurazione.model.Giornale;
import it.govpay.common.configurazione.service.ConfigurazioneService;
import it.govpay.common.gde.AbstractGdeService;
import it.govpay.common.gde.GdeEventInfo;
import it.govpay.gde.client.beans.ComponenteEvento;
import it.govpay.gde.client.beans.Header;
import it.govpay.gde.client.beans.NuovoEvento;
import it.govpay.gpd.client.beans.PaymentPositionModel;
import it.govpay.gpd.client.beans.PaymentPositionModelBaseResponse;
import it.govpay.gpd.client.v3.beans.PaymentPositionModelResponseV3;
import it.govpay.gpd.client.v3.beans.PaymentPositionModelV3;
import it.govpay.gpd.config.BatchInfraConfig;
import it.govpay.gpd.costanti.Costanti;
import it.govpay.gpd.entity.PosizioneDebitoriaGpdEntity;
import it.govpay.gpd.entity.VersamentoGpdEntity;
import it.govpay.gpd.gde.mapper.EventoGdpMapperImpl;
import it.govpay.gpd.gde.utils.GdeUtils;
import it.govpay.gpd.service.GpdApiService;
import it.govpay.gpd.utils.OffsetDateTimeSerializer;
import it.govpay.gpd.utils.Utils;

@Service
public class GdeService extends AbstractGdeService {

	private static final Logger logger = LoggerFactory.getLogger(GdeService.class);

	private final GpdApiService gpdApiService;

	@Value(BatchInfraConfig.CLUSTER_ID)
	private String clusterId;

	private final EventoGdpMapperImpl eventoGdpMapper;

	private final ConfigurazioneService configurazioneService;

	/** Serializza i payload degli eventi: le date hanno il formato dei messaggi scambiati con il GPD. */
	private final ObjectMapper payloadObjectMapper;

	public GdeService(ObjectMapper objectMapper,
			@Qualifier("asyncHttpExecutor") Executor asyncHttpExecutor,
			ConfigurazioneService configurazioneService,
			EventoGdpMapperImpl eventoGdpMapper,
			GpdApiService gpdApiService) {
		super(objectMapper, asyncHttpExecutor, configurazioneService);
		this.configurazioneService = configurazioneService;
		this.eventoGdpMapper = eventoGdpMapper;
		this.gpdApiService = gpdApiService;
		this.payloadObjectMapper = objectMapper.rebuild()
				.addModule(new SimpleModule().addSerializer(OffsetDateTime.class,
						new OffsetDateTimeSerializer(Costanti.PATTERN_DATA_JSON_YYYY_MM_DD_T_HH_MM_SS_SSS)))
				.build();
	}

	@Override
	protected String getGdeEndpoint() {
		return configurazioneService.getServizioGDE().getUrl() + Costanti.EVENTI;
	}

	@Override
	protected NuovoEvento convertToGdeEvent(GdeEventInfo eventInfo) {
		throw new UnsupportedOperationException(
				"GdeService usa sendEventAsync(NuovoEvento) direttamente, non il pattern GdeEventInfo");
	}

	@Override
	protected GdeInterfaccia getConfigurazioneComponente(ComponenteEvento componente, Giornale giornale) {
		if (componente == null || giornale == null) {
			return null;
		}
		return switch (componente) {
			case API_PAGOPA -> giornale.getApiPagoPA();
			case API_ENTE -> giornale.getApiEnte();
			case API_PAGAMENTO -> giornale.getApiPagamento();
			case API_RAGIONERIA -> giornale.getApiRagioneria();
			case API_BACKOFFICE -> giornale.getApiBackoffice();
			case API_PENDENZE -> giornale.getApiPendenze();
			case API_BACKEND_IO -> giornale.getApiBackendIO();
			case API_MAGGIOLI_JPPA -> giornale.getApiMaggioliJPPA();
			default -> null;
		};
	}

	@Override
	public boolean isAbilitato() {
		try {
			return super.isAbilitato();
		} catch (Exception e) {
			logger.debug("Servizio GDE non configurato: {}", e.getMessage());
			return false;
		}
	}

	public void sendEventAsync(NuovoEvento nuovoEvento) {
		if (!isAbilitato()) {
			logger.debug("Spedizione evento per la pendenza [IdA2A:{}, ID:{}] al GDE non abilitata.", nuovoEvento.getIdA2A(), nuovoEvento.getIdPendenza());
			return;
		}
		logger.info("Spedizione evento per la pendenza [IdA2A:{}, ID:{}] al GDE...", nuovoEvento.getIdA2A(), nuovoEvento.getIdPendenza());
		CompletableFuture.runAsync(() -> {
			try {
				getGdeRestTemplate().postForEntity(getGdeEndpoint(), nuovoEvento, Void.class);
				logger.info("Spedizione evento per la pendenza [IdA2A:{}, ID:{}] al GDE completata con successo.", nuovoEvento.getIdA2A(), nuovoEvento.getIdPendenza());
			} catch (Exception ex) {
				logger.warn("Spedizione evento per la pendenza [IdA2A:{}, ID:{}] al GDE completata con errore: {}",
						nuovoEvento.getIdA2A(), nuovoEvento.getIdPendenza(), ex.getMessage());
				logger.debug("Dettaglio errore GDE:", ex);
			} finally {
				HttpDataHolder.clear();
			}
		}, this.asyncExecutor);
	}

	public static String getHttpMethod(String tipoEvento) {
		switch (tipoEvento) {
		case Costanti.CREATE_POSITION:
			return HttpMethod.POST.name();
		case Costanti.UPDATE_POSITION:
			return HttpMethod.PUT.name();
		case Costanti.PUBLISH_POSITION:
			return HttpMethod.POST.name();
		case Costanti.DELETE_POSITION:
			return HttpMethod.DELETE.name();
		case Costanti.GET_ORGANIZATION_DEBT_POSITION_BY_IUPD:
			return HttpMethod.GET.name();
		default:
			return null;
		}
	}

	private String getGpdBasePath(VersamentoGpdEntity versamentoGpdEntity) {
		try {
			return this.gpdApiService.getGpdBasePath(versamentoGpdEntity.getCodDominio());
		} catch (Exception e) {
			logger.warn("Impossibile risolvere il base path GPD per il dominio {}: {}", versamentoGpdEntity.getCodDominio(), e.getMessage());
			return "";
		}
	}

	private String getGpdBasePathV3(PosizioneDebitoriaGpdEntity posizioneDebitoriaGpdEntity) {
		try {
			return this.gpdApiService.getGpdBasePathV3(posizioneDebitoriaGpdEntity.getCodDominio());
		} catch (Exception e) {
			logger.warn("Impossibile risolvere il base path GPD v3 per il dominio {}: {}", posizioneDebitoriaGpdEntity.getCodDominio(), e.getMessage());
			return "";
		}
	}

	public void salvaCreatePositionOk(PaymentPositionModel request, String xRequestId,
			OffsetDateTime dataStart, OffsetDateTime dataEnd, VersamentoGpdEntity versamentoGpdEntity, ResponseEntity<PaymentPositionModel> response) {
		String basePath = getGpdBasePath(versamentoGpdEntity);
		String url = GdeUtils.creaUrlCreatePosition(versamentoGpdEntity.getCodDominio(), basePath, Costanti.ORGANIZATIONS_DEBT_POSITIONS, Boolean.TRUE);
		NuovoEvento nuovoEvento = this.creaEventoOK(versamentoGpdEntity, Costanti.CREATE_POSITION, xRequestId, dataStart, dataEnd);

		this.salvaInvio(nuovoEvento, dataEnd, url, xRequestId, request, response, null);
	}

	public void salvaCreatePositionKo(PaymentPositionModel request, String xRequestId,
			OffsetDateTime dataStart, OffsetDateTime dataEnd, VersamentoGpdEntity versamentoGpdEntity, ResponseEntity<PaymentPositionModel> response, RestClientException e) {
		String basePath = getGpdBasePath(versamentoGpdEntity);
		String url = GdeUtils.creaUrlCreatePosition(versamentoGpdEntity.getCodDominio(), basePath, Costanti.ORGANIZATIONS_DEBT_POSITIONS, Boolean.TRUE);
		NuovoEvento nuovoEvento = this.creaEventoKO(versamentoGpdEntity, Costanti.CREATE_POSITION, xRequestId, dataStart, dataEnd, response, e);

		this.salvaInvio(nuovoEvento, dataEnd, url, xRequestId, request, response, e);
	}

	public void salvaUpdatePositionOk(PaymentPositionModel request, String xRequestId,
			OffsetDateTime dataStart, OffsetDateTime dataEnd, VersamentoGpdEntity versamentoGpdEntity, ResponseEntity<PaymentPositionModel> response) {
		String basePath = getGpdBasePath(versamentoGpdEntity);
		String url = GdeUtils.creaUrlUpdatePosition(versamentoGpdEntity.getCodDominio(), Utils.generaIupd(versamentoGpdEntity), basePath, Costanti.ORGANIZATIONS_DEBT_POSITIONS_IUPD, Boolean.TRUE);
		NuovoEvento nuovoEvento = this.creaEventoOK(versamentoGpdEntity, Costanti.UPDATE_POSITION, xRequestId, dataStart, dataEnd);

		this.salvaInvio(nuovoEvento, dataEnd, url, xRequestId, request, response, null);
	}

	public void salvaUpdatePositionKo(PaymentPositionModel request, String xRequestId,
			OffsetDateTime dataStart, OffsetDateTime dataEnd, VersamentoGpdEntity versamentoGpdEntity, ResponseEntity<PaymentPositionModel> response, RestClientException e) {
		String basePath = getGpdBasePath(versamentoGpdEntity);
		String url = GdeUtils.creaUrlUpdatePosition(versamentoGpdEntity.getCodDominio(), Utils.generaIupd(versamentoGpdEntity), basePath, Costanti.ORGANIZATIONS_DEBT_POSITIONS_IUPD, Boolean.TRUE);
		NuovoEvento nuovoEvento = this.creaEventoKO(versamentoGpdEntity, Costanti.UPDATE_POSITION, xRequestId, dataStart, dataEnd, response, e);

		this.salvaInvio(nuovoEvento, dataEnd, url, xRequestId, request, response, e);
	}

	public void salvaPublishPositionOk(String xRequestId,
			OffsetDateTime dataStart, OffsetDateTime dataEnd, VersamentoGpdEntity versamentoGpdEntity, ResponseEntity<PaymentPositionModel> response) {
		String basePath = getGpdBasePath(versamentoGpdEntity);
		String url = GdeUtils.creaUrlUpdatePosition(versamentoGpdEntity.getCodDominio(), Utils.generaIupd(versamentoGpdEntity), basePath, Costanti.ORGANIZATIONS_DEBT_POSITIONS_IUPD_PUBLISH, null);
		NuovoEvento nuovoEvento = this.creaEventoOK(versamentoGpdEntity, Costanti.PUBLISH_POSITION, xRequestId, dataStart, dataEnd);

		this.salvaInvio(nuovoEvento, dataEnd, url, xRequestId, null, response, null);
	}

	public void salvaPublishPositionKo(String xRequestId,
			OffsetDateTime dataStart, OffsetDateTime dataEnd, VersamentoGpdEntity versamentoGpdEntity, ResponseEntity<PaymentPositionModel> response, RestClientException e) {
		String basePath = getGpdBasePath(versamentoGpdEntity);
		String url = GdeUtils.creaUrlUpdatePosition(versamentoGpdEntity.getCodDominio(), Utils.generaIupd(versamentoGpdEntity), basePath, Costanti.ORGANIZATIONS_DEBT_POSITIONS_IUPD_PUBLISH, null);
		NuovoEvento nuovoEvento = this.creaEventoKO(versamentoGpdEntity, Costanti.PUBLISH_POSITION, xRequestId, dataStart, dataEnd, response, e);

		this.salvaInvio(nuovoEvento, dataEnd, url, xRequestId, null, response, e);
	}

	public void salvaGetPositionOk(String xRequestId,
			OffsetDateTime dataStart, OffsetDateTime dataEnd, VersamentoGpdEntity versamentoGpdEntity, ResponseEntity<PaymentPositionModelBaseResponse> response) {
		String basePath = getGpdBasePath(versamentoGpdEntity);
		String url = GdeUtils.creaUrlUpdatePosition(versamentoGpdEntity.getCodDominio(), Utils.generaIupd(versamentoGpdEntity), basePath, Costanti.ORGANIZATIONS_DEBT_POSITIONS_IUPD, null);
		NuovoEvento nuovoEvento = this.creaEventoOK(versamentoGpdEntity, Costanti.GET_ORGANIZATION_DEBT_POSITION_BY_IUPD, xRequestId, dataStart, dataEnd);

		this.salvaInvio(nuovoEvento, dataEnd, url, xRequestId, null, response, null);
	}

	public void salvaGetPositionKo(String xRequestId,
			OffsetDateTime dataStart, OffsetDateTime dataEnd, VersamentoGpdEntity versamentoGpdEntity, ResponseEntity<PaymentPositionModelBaseResponse> response, RestClientException e) {
		String basePath = getGpdBasePath(versamentoGpdEntity);
		String url = GdeUtils.creaUrlUpdatePosition(versamentoGpdEntity.getCodDominio(), Utils.generaIupd(versamentoGpdEntity), basePath, Costanti.ORGANIZATIONS_DEBT_POSITIONS_IUPD, null);
		NuovoEvento nuovoEvento = this.creaEventoKO(versamentoGpdEntity, Costanti.GET_ORGANIZATION_DEBT_POSITION_BY_IUPD, xRequestId, dataStart, dataEnd, response, e);

		this.salvaInvio(nuovoEvento, dataEnd, url, xRequestId, null, response, e);
	}

	// ==================== Eventi a grana di posizione debitoria (modello v3) ====================

	public void salvaCreatePositionOk(PaymentPositionModelV3 request, String xRequestId,
			OffsetDateTime dataStart, OffsetDateTime dataEnd, PosizioneDebitoriaGpdEntity posizioneDebitoriaGpdEntity, ResponseEntity<PaymentPositionModelV3> response) {
		String basePath = getGpdBasePathV3(posizioneDebitoriaGpdEntity);
		String url = GdeUtils.creaUrlCreatePosition(posizioneDebitoriaGpdEntity.getCodDominio(), basePath, Costanti.ORGANIZATIONS_DEBT_POSITIONS, Boolean.TRUE);
		NuovoEvento nuovoEvento = this.creaEventoOK(posizioneDebitoriaGpdEntity, Costanti.CREATE_POSITION, xRequestId, dataStart, dataEnd);

		this.salvaInvio(nuovoEvento, dataEnd, url, xRequestId, request, response, null);
	}

	public void salvaCreatePositionKo(PaymentPositionModelV3 request, String xRequestId,
			OffsetDateTime dataStart, OffsetDateTime dataEnd, PosizioneDebitoriaGpdEntity posizioneDebitoriaGpdEntity, ResponseEntity<PaymentPositionModelV3> response, RestClientException e) {
		String basePath = getGpdBasePathV3(posizioneDebitoriaGpdEntity);
		String url = GdeUtils.creaUrlCreatePosition(posizioneDebitoriaGpdEntity.getCodDominio(), basePath, Costanti.ORGANIZATIONS_DEBT_POSITIONS, Boolean.TRUE);
		NuovoEvento nuovoEvento = this.creaEventoKO(posizioneDebitoriaGpdEntity, Costanti.CREATE_POSITION, xRequestId, dataStart, dataEnd, response, e);

		this.salvaInvio(nuovoEvento, dataEnd, url, xRequestId, request, response, e);
	}

	public void salvaUpdatePositionOk(PaymentPositionModelV3 request, String xRequestId,
			OffsetDateTime dataStart, OffsetDateTime dataEnd, PosizioneDebitoriaGpdEntity posizioneDebitoriaGpdEntity, ResponseEntity<PaymentPositionModelV3> response, boolean toPublish) {
		String basePath = getGpdBasePathV3(posizioneDebitoriaGpdEntity);
		String url = GdeUtils.creaUrlUpdatePosition(posizioneDebitoriaGpdEntity.getCodDominio(), Utils.generaIupdPosizione(posizioneDebitoriaGpdEntity), basePath, Costanti.ORGANIZATIONS_DEBT_POSITIONS_IUPD, toPublish);
		NuovoEvento nuovoEvento = this.creaEventoOK(posizioneDebitoriaGpdEntity, Costanti.UPDATE_POSITION, xRequestId, dataStart, dataEnd);

		this.salvaInvio(nuovoEvento, dataEnd, url, xRequestId, request, response, null);
	}

	public void salvaUpdatePositionKo(PaymentPositionModelV3 request, String xRequestId,
			OffsetDateTime dataStart, OffsetDateTime dataEnd, PosizioneDebitoriaGpdEntity posizioneDebitoriaGpdEntity, ResponseEntity<PaymentPositionModelV3> response, RestClientException e, boolean toPublish) {
		String basePath = getGpdBasePathV3(posizioneDebitoriaGpdEntity);
		String url = GdeUtils.creaUrlUpdatePosition(posizioneDebitoriaGpdEntity.getCodDominio(), Utils.generaIupdPosizione(posizioneDebitoriaGpdEntity), basePath, Costanti.ORGANIZATIONS_DEBT_POSITIONS_IUPD, toPublish);
		NuovoEvento nuovoEvento = this.creaEventoKO(posizioneDebitoriaGpdEntity, Costanti.UPDATE_POSITION, xRequestId, dataStart, dataEnd, response, e);

		this.salvaInvio(nuovoEvento, dataEnd, url, xRequestId, request, response, e);
	}

	public void salvaDeletePositionOk(String xRequestId,
			OffsetDateTime dataStart, OffsetDateTime dataEnd, PosizioneDebitoriaGpdEntity posizioneDebitoriaGpdEntity, ResponseEntity<String> response) {
		String basePath = getGpdBasePathV3(posizioneDebitoriaGpdEntity);
		String url = GdeUtils.creaUrlUpdatePosition(posizioneDebitoriaGpdEntity.getCodDominio(), Utils.generaIupdPosizione(posizioneDebitoriaGpdEntity), basePath, Costanti.ORGANIZATIONS_DEBT_POSITIONS_IUPD, null);
		NuovoEvento nuovoEvento = this.creaEventoOK(posizioneDebitoriaGpdEntity, Costanti.DELETE_POSITION, xRequestId, dataStart, dataEnd);

		this.salvaInvio(nuovoEvento, dataEnd, url, xRequestId, null, response, null);
	}

	public void salvaDeletePositionKo(String xRequestId,
			OffsetDateTime dataStart, OffsetDateTime dataEnd, PosizioneDebitoriaGpdEntity posizioneDebitoriaGpdEntity, ResponseEntity<String> response, RestClientException e) {
		String basePath = getGpdBasePathV3(posizioneDebitoriaGpdEntity);
		String url = GdeUtils.creaUrlUpdatePosition(posizioneDebitoriaGpdEntity.getCodDominio(), Utils.generaIupdPosizione(posizioneDebitoriaGpdEntity), basePath, Costanti.ORGANIZATIONS_DEBT_POSITIONS_IUPD, null);
		NuovoEvento nuovoEvento = this.creaEventoKO(posizioneDebitoriaGpdEntity, Costanti.DELETE_POSITION, xRequestId, dataStart, dataEnd, response, e);

		this.salvaInvio(nuovoEvento, dataEnd, url, xRequestId, null, response, e);
	}

	public void salvaPublishPositionOk(String xRequestId,
			OffsetDateTime dataStart, OffsetDateTime dataEnd, PosizioneDebitoriaGpdEntity posizioneDebitoriaGpdEntity, ResponseEntity<PaymentPositionModelV3> response) {
		String basePath = getGpdBasePathV3(posizioneDebitoriaGpdEntity);
		String url = GdeUtils.creaUrlUpdatePosition(posizioneDebitoriaGpdEntity.getCodDominio(), Utils.generaIupdPosizione(posizioneDebitoriaGpdEntity), basePath, Costanti.ORGANIZATIONS_DEBT_POSITIONS_IUPD_PUBLISH, null);
		NuovoEvento nuovoEvento = this.creaEventoOK(posizioneDebitoriaGpdEntity, Costanti.PUBLISH_POSITION, xRequestId, dataStart, dataEnd);

		this.salvaInvio(nuovoEvento, dataEnd, url, xRequestId, null, response, null);
	}

	public void salvaPublishPositionKo(String xRequestId,
			OffsetDateTime dataStart, OffsetDateTime dataEnd, PosizioneDebitoriaGpdEntity posizioneDebitoriaGpdEntity, ResponseEntity<PaymentPositionModelV3> response, RestClientException e) {
		String basePath = getGpdBasePathV3(posizioneDebitoriaGpdEntity);
		String url = GdeUtils.creaUrlUpdatePosition(posizioneDebitoriaGpdEntity.getCodDominio(), Utils.generaIupdPosizione(posizioneDebitoriaGpdEntity), basePath, Costanti.ORGANIZATIONS_DEBT_POSITIONS_IUPD_PUBLISH, null);
		NuovoEvento nuovoEvento = this.creaEventoKO(posizioneDebitoriaGpdEntity, Costanti.PUBLISH_POSITION, xRequestId, dataStart, dataEnd, response, e);

		this.salvaInvio(nuovoEvento, dataEnd, url, xRequestId, null, response, e);
	}

	public void salvaGetPositionOk(String xRequestId,
			OffsetDateTime dataStart, OffsetDateTime dataEnd, PosizioneDebitoriaGpdEntity posizioneDebitoriaGpdEntity, ResponseEntity<PaymentPositionModelResponseV3> response) {
		String basePath = getGpdBasePathV3(posizioneDebitoriaGpdEntity);
		String url = GdeUtils.creaUrlUpdatePosition(posizioneDebitoriaGpdEntity.getCodDominio(), Utils.generaIupdPosizione(posizioneDebitoriaGpdEntity), basePath, Costanti.ORGANIZATIONS_DEBT_POSITIONS_IUPD, null);
		NuovoEvento nuovoEvento = this.creaEventoOK(posizioneDebitoriaGpdEntity, Costanti.GET_ORGANIZATION_DEBT_POSITION_BY_IUPD, xRequestId, dataStart, dataEnd);

		this.salvaInvio(nuovoEvento, dataEnd, url, xRequestId, null, response, null);
	}

	public void salvaGetPositionKo(String xRequestId,
			OffsetDateTime dataStart, OffsetDateTime dataEnd, PosizioneDebitoriaGpdEntity posizioneDebitoriaGpdEntity, ResponseEntity<PaymentPositionModelResponseV3> response, RestClientException e) {
		String basePath = getGpdBasePathV3(posizioneDebitoriaGpdEntity);
		String url = GdeUtils.creaUrlUpdatePosition(posizioneDebitoriaGpdEntity.getCodDominio(), Utils.generaIupdPosizione(posizioneDebitoriaGpdEntity), basePath, Costanti.ORGANIZATIONS_DEBT_POSITIONS_IUPD, null);
		NuovoEvento nuovoEvento = this.creaEventoKO(posizioneDebitoriaGpdEntity, Costanti.GET_ORGANIZATION_DEBT_POSITION_BY_IUPD, xRequestId, dataStart, dataEnd, response, e);

		this.salvaInvio(nuovoEvento, dataEnd, url, xRequestId, null, response, e);
	}

	private void salvaInvio(NuovoEvento nuovoEvento, OffsetDateTime dataEnd, String url, String xRequestId, Object request,
			ResponseEntity<?> responseEntity, RestClientException e) {

		List<Header> headerRichiesta = GdeUtils.creaHeaderRichiesta(false);
		GdeUtils.aggiungiHeaderXRequestId(headerRichiesta, xRequestId);

		this.eventoGdpMapper.creaParametriRichiesta(nuovoEvento, url, getHttpMethod(nuovoEvento.getTipoEvento()), headerRichiesta);
		this.eventoGdpMapper.creaParametriRisposta(nuovoEvento, dataEnd, responseEntity, e);

		GdeUtils.serializzaPayload(this.payloadObjectMapper, nuovoEvento, request, responseEntity, e);

		this.sendEventAsync(nuovoEvento);
	}

	public NuovoEvento creaEventoOK(VersamentoGpdEntity versamentoGpdEntity, String tipoEvento, String transactionId, OffsetDateTime dataStart, OffsetDateTime dataEnd) {
		NuovoEvento nuovoEvento = this.eventoGdpMapper.mapEventoOk(versamentoGpdEntity, tipoEvento, transactionId, dataStart, dataEnd);
		nuovoEvento.setClusterId(this.clusterId);
		return nuovoEvento;
	}

	public NuovoEvento creaEventoKO(VersamentoGpdEntity versamentoGpdEntity, String tipoEvento, String transactionId,
			OffsetDateTime dataStart, OffsetDateTime dataEnd, ResponseEntity<?> responseEntity, RestClientException e) {
		NuovoEvento nuovoEvento = this.eventoGdpMapper.mapEventoKo(versamentoGpdEntity, tipoEvento, transactionId, dataStart, dataEnd,	responseEntity, e);
		nuovoEvento.setClusterId(this.clusterId);
		return nuovoEvento;
	}

	public NuovoEvento creaEventoOK(PosizioneDebitoriaGpdEntity posizioneDebitoriaGpdEntity, String tipoEvento, String transactionId, OffsetDateTime dataStart, OffsetDateTime dataEnd) {
		NuovoEvento nuovoEvento = this.eventoGdpMapper.mapEventoOk(posizioneDebitoriaGpdEntity, tipoEvento, transactionId, dataStart, dataEnd);
		nuovoEvento.setClusterId(this.clusterId);
		return nuovoEvento;
	}

	public NuovoEvento creaEventoKO(PosizioneDebitoriaGpdEntity posizioneDebitoriaGpdEntity, String tipoEvento, String transactionId,
			OffsetDateTime dataStart, OffsetDateTime dataEnd, ResponseEntity<?> responseEntity, RestClientException e) {
		NuovoEvento nuovoEvento = this.eventoGdpMapper.mapEventoKo(posizioneDebitoriaGpdEntity, tipoEvento, transactionId, dataStart, dataEnd, responseEntity, e);
		nuovoEvento.setClusterId(this.clusterId);
		return nuovoEvento;
	}
}
