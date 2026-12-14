package dev.ikechi.lendflow.demo;

import java.time.Instant;
import java.time.LocalDate;

import dev.ikechi.lendflow.servicing.ServicingDtos.RunView;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public final class DemoDtos {

	private DemoDtos() {
	}

	public record ClockView(
			@Schema(description = "Today's business date, including the time machine's offset") LocalDate today,
			@Schema(description = "The real date in the business time zone") LocalDate realToday,
			@Schema(description = "Days the business date is ahead of the real date") int offsetDays,
			@Schema(description = "When the demo next resets on its own") Instant nextResetAt) {
	}

	public record TravelRequest(@Schema(example = "7") @Min(1) @Max(90) int days) {
	}

	public record TravelResult(ClockView clock,
			@Schema(description = "The servicing run for the new date; null if another run was already going")
			RunView servicing) {
	}

}
