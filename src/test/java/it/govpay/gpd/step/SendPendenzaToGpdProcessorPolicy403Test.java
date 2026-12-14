package it.govpay.gpd.step;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/**
 * Risoluzione della policy sulle pendenze rifiutate con 403: nome nuovo, nome deprecato e default.
 */
class SendPendenzaToGpdProcessorPolicy403Test {

	private static boolean risolvi(MockEnvironment env) {
		return Boolean.parseBoolean(env.resolveRequiredPlaceholders(SendPendenzaToGpdProcessor.PLACEHOLDER_SCARTA_403));
	}

	@Test
	void defaultFalse() {
		assertFalse(risolvi(new MockEnvironment()));
	}

	@Test
	void nuovaProprieta() {
		assertTrue(risolvi(new MockEnvironment().withProperty(SendPendenzaToGpdProcessor.PROP_SCARTA_403, "true")));
	}

	@Test
	void proprietaDeprecataAncoraLetta() {
		assertTrue(risolvi(new MockEnvironment().withProperty(SendPendenzaToGpdProcessor.PROP_REINVIO_403_DEPRECATA, "true")));
	}

	@Test
	void nuovaProprietaHaPrecedenza() {
		MockEnvironment env = new MockEnvironment()
				.withProperty(SendPendenzaToGpdProcessor.PROP_REINVIO_403_DEPRECATA, "true")
				.withProperty(SendPendenzaToGpdProcessor.PROP_SCARTA_403, "false");
		assertFalse(risolvi(env));
	}
}
