package it.govpay.gpd.utils;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.SimpleDateFormat;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Locale;
import java.util.UUID;

import org.apache.commons.lang3.StringUtils;

import it.govpay.gpd.costanti.Costanti;
import it.govpay.gpd.entity.VersamentoGpdEntity;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class Utils {

	private static final DecimalFormat nFormatter = new DecimalFormat("0.00", new DecimalFormatSymbols(Locale.ENGLISH));
	
	public static boolean invocaPublish(OffsetDateTime validityDate, boolean toPublish) {
		return !(toPublish && validityDate == null);
	}
	
	public static String generaIupd(VersamentoGpdEntity versamentoGpdEntity) {
		return versamentoGpdEntity.getCodDominio() + versamentoGpdEntity.getCodApplicazione() + versamentoGpdEntity.getCodVersamentoEnte();
	}
	
	public static String creaXRequestId() {
		return UUID.randomUUID().toString();
	}
	
	public static SimpleDateFormat newSimpleDateFormat(String pattern) {
		SimpleDateFormat sdf = new SimpleDateFormat(pattern);
		sdf.setLenient(false);
		return sdf;
	}
	
	public static String printImporto(BigDecimal value, boolean removeDecimalSeparator) {
		DecimalFormatSymbols custom=new DecimalFormatSymbols();
		custom.setDecimalSeparator('.');
		
		DecimalFormat format = new DecimalFormat();
		format.setDecimalFormatSymbols(custom);
		format.setGroupingUsed(false);
		format.setMaximumFractionDigits(2);
		format.setMinimumFractionDigits(2);
		
		String formatValue = format.format(value);
		
		if(removeDecimalSeparator) {
			formatValue = formatValue.replace(".", "");
		}
		
		return formatValue;
	}
	
	public static boolean isValidIuv(VersamentoGpdEntity versamento) {
		return versamento.getIuvVersamento() != null;
	}
	
	public static boolean isValidDueDate(VersamentoGpdEntity versamento) {
		LocalDateTime validityDate = calcolaDueDate(versamento, false, false);
		
		return !validityDate.isBefore(LocalDateTime.now(Costanti.FUSO_ORARIO));
	}
	
	public static LocalDateTime calcolaDueDate(VersamentoGpdEntity versamento, boolean allowNull) {
		return calcolaDueDate(versamento, allowNull, true);
	}
	
	public static LocalDateTime calcolaDueDate(VersamentoGpdEntity versamento, boolean allowNull, boolean extendDate) {
		LocalDateTime toReturn = null;
		
		if(versamento.getDataScadenza() != null) {
			toReturn = versamento.getDataScadenza();
		} else if(versamento.getDataValidita() != null) {
			toReturn = versamento.getDataValidita();
		} else {
			if (allowNull) {
				return estendiDueDate(null);
			}
			return LocalDateTime.parse("2999-12-31T23:59:59.999"); //31.12.2999
		}   
		
		if (extendDate) {
			toReturn = estendiDueDate(toReturn);
		}
		
		return toReturn;
	}	
	
	/**
	 * Estende la data di scadenza a fine giornata perche' pagoPA accetta un date time mentre su GovPay e' un date 
	 * 
	 * @param localDateTime
	 * @return
	 */
	public static LocalDateTime estendiDueDate(LocalDateTime localDateTime) {
		if(localDateTime == null) {
            return null;
        }
		
		return localDateTime.withHour(23).withMinute(59).withSecond(59).withNano(999999999);
	}

	public static OffsetDateTime toOffsetDateTime(LocalDateTime date, String timeZone) {
		if(date == null) return null;
		ZoneId zoneId = ZoneId.of(timeZone);
		return date.atZone(zoneId).toOffsetDateTime();
	}
	
	public static String formattaCausaleRFS(String iuv) {
		return iuv.replaceAll("(.{4})", "$1 ");
	}
	
	public static String buildCausaleSingoloVersamento(String iuv, Double importoTotale, String descrizione, String descrizioneCausaleRPT) {
		StringBuilder sb = new StringBuilder();
		//Controllo se lo IUV che mi e' stato passato e' ISO11640:2011
		if(IuvUtils.checkISO11640(iuv)) {
			sb.append("/RFS/");
			// Issue #366. Formato causale RFS prevede uno spazio ogni 4 cifre dello IUV
			sb.append(formattaCausaleRFS(iuv).trim());
		}else { 
			sb.append("/RFB/");
			sb.append(iuv);
		}
		
		sb.append('/');
		sb.append(nFormatter.format(BigDecimal.valueOf(importoTotale)));
		if(StringUtils.isNotEmpty(descrizioneCausaleRPT)) {
			sb.append("/TXT/").append(descrizioneCausaleRPT);
		} else {
			if(StringUtils.isNotEmpty(descrizione)) {
				sb.append("/TXT/").append(descrizione);
			}
		}
		
		if(sb.toString().length() > 140)
			return sb.toString().substring(0, 140);
		
		return sb.toString();
	}
}
