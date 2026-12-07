package dev.ikechi.lendflow.config;

import java.math.BigDecimal;
import java.time.ZoneId;

import dev.ikechi.lendflow.domain.finance.DebtToIncome;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Application settings under {@code app.*}. Values here are defaults; the admin settings screen
 * (settings table) will override the finance ones later.
 */
@ConfigurationProperties("app")
public record AppProperties(@DefaultValue Business business, @DefaultValue Finance finance) {

	/** @param timezone business time zone; "today" for every business rule is read in this zone */
	public record Business(@DefaultValue("America/Toronto") ZoneId timezone) {
	}

	/**
	 * @param aprWarningCap APR above which products and the calculator warn (fraction; 0.35 = 35%)
	 * @param dtiGreenMax   debt-to-income up to which affordability shows green (0.36 = 36%)
	 * @param dtiAmberMax   debt-to-income up to which it shows amber; above is red (0.43 = 43%)
	 */
	public record Finance(@DefaultValue("0.35") BigDecimal aprWarningCap, @DefaultValue("0.36") BigDecimal dtiGreenMax,
			@DefaultValue("0.43") BigDecimal dtiAmberMax) {

		public DebtToIncome.Thresholds dtiThresholds() {
			return new DebtToIncome.Thresholds(dtiGreenMax, dtiAmberMax);
		}

	}

}
