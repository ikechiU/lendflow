package dev.ikechi.lendflow.product;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;

import dev.ikechi.lendflow.config.AppProperties;
import dev.ikechi.lendflow.domain.finance.BusinessClock;
import dev.ikechi.lendflow.domain.finance.FeeType;
import dev.ikechi.lendflow.domain.finance.LoanQuote;
import dev.ikechi.lendflow.domain.finance.LoanTerms;
import dev.ikechi.lendflow.domain.finance.OriginationFee;
import dev.ikechi.lendflow.product.ProductDtos.Fee;
import dev.ikechi.lendflow.product.ProductDtos.ProductRequest;
import dev.ikechi.lendflow.product.ProductDtos.ProductResponse;
import dev.ikechi.lendflow.web.ApiProblemException;
import dev.ikechi.lendflow.web.Percent;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProductService {

	private final LoanProductRepository products;

	private final BusinessClock businessClock;

	private final Clock clock;

	private final AppProperties properties;

	public ProductService(LoanProductRepository products, BusinessClock businessClock, Clock clock,
			AppProperties properties) {
		this.products = products;
		this.businessClock = businessClock;
		this.clock = clock;
		this.properties = properties;
	}

	@Transactional(readOnly = true)
	public List<ProductResponse> list(boolean includeInactive) {
		List<LoanProduct> found = includeInactive ? products.findAllByOrderByActiveDescNameAsc()
				: products.findByActiveTrueOrderByNameAsc();
		return found.stream().map(this::toResponse).toList();
	}

	@Transactional(readOnly = true)
	public ProductResponse get(long id, boolean includeInactive) {
		LoanProduct product = find(id);
		if (!product.isActive() && !includeInactive) {
			throw notFound();
		}
		return toResponse(product);
	}

	@Transactional
	public ProductResponse create(ProductRequest request) {
		if (products.existsByCode(request.code())) {
			throw new ApiProblemException(HttpStatus.CONFLICT, "Code already used",
					"A product with code " + request.code() + " already exists.");
		}
		LoanProduct product = new LoanProduct(request.code(), clock.instant());
		product.apply(validated(request), clock.instant());
		return toResponse(products.saveAndFlush(product));
	}

	@Transactional
	public ProductResponse update(long id, ProductRequest request) {
		LoanProduct product = find(id);
		if (!product.getCode().equals(request.code())) {
			throw new ApiProblemException(HttpStatus.UNPROCESSABLE_CONTENT, "Code cannot change",
					"A product's code is fixed once it is created.");
		}
		if (request.version() == null || request.version() != product.getVersion()) {
			throw new ApiProblemException(HttpStatus.CONFLICT, "Product changed",
					"Someone else saved this product while you were editing. Reload and try again.");
		}
		product.apply(validated(request), clock.instant());
		return toResponse(products.saveAndFlush(product));
	}

	LoanProduct find(long id) {
		return products.findById(id).orElseThrow(ProductService::notFound);
	}

	private static ApiProblemException notFound() {
		return new ApiProblemException(HttpStatus.NOT_FOUND, "Product not found", "No such loan product.");
	}

	/** Converts percent to fractions and checks the combination prices at every corner of its ranges. */
	private LoanProduct.Terms validated(ProductRequest r) {
		if (r.maxAmount().compareTo(r.minAmount()) < 0) {
			throw new IllegalArgumentException("maximum amount must be at least the minimum amount");
		}
		if (r.maxTerm() < r.minTerm()) {
			throw new IllegalArgumentException("maximum term must be at least the minimum term");
		}
		if (r.maxTerm() > r.frequency().maxTermCount()) {
			throw new IllegalArgumentException("term must be at most " + r.frequency().maxTermCount() + " "
					+ r.frequency().name().toLowerCase() + " installments");
		}
		LoanProduct.Terms terms = new LoanProduct.Terms(r.name().trim(),
				(r.description() == null) ? "" : r.description().trim(), r.minAmount(), r.maxAmount(), r.minTerm(),
				r.maxTerm(), r.frequency(), r.interestMethod(), Percent.toFraction(r.annualRatePercent()), fee(r.fee()),
				r.graceDays(), Percent.toFraction(r.lateFeePercent()), r.active());
		maxApr(terms); // throws IllegalArgumentException (422) if any corner cannot be priced
		return terms;
	}

	private static OriginationFee fee(Fee fee) {
		if (fee == null) {
			return OriginationFee.NONE;
		}
		return new OriginationFee(fee.type(),
				(fee.type() == FeeType.PERCENT) ? Percent.toFraction(fee.value()) : fee.value());
	}

	/** APR is highest at one of the four corners of the amount and term ranges. */
	private BigDecimal maxApr(LoanProduct.Terms t) {
		BigDecimal max = BigDecimal.ZERO;
		for (BigDecimal amount : List.of(t.minAmount(), t.maxAmount())) {
			for (int term : new int[] { t.minTerm(), t.maxTerm() }) {
				LoanTerms terms = new LoanTerms(amount, t.annualRate(), term, t.frequency(), t.interestMethod(), t.fee(),
						businessClock.today());
				max = max.max(LoanQuote.of(terms).cost().apr());
			}
		}
		return max;
	}

	ProductResponse toResponse(LoanProduct p) {
		OriginationFee fee = p.fee();
		LoanProduct.Terms terms = new LoanProduct.Terms(p.getName(), p.getDescription(), p.getMinAmount(),
				p.getMaxAmount(), p.getMinTerm(), p.getMaxTerm(), p.getFrequency(), p.getInterestMethod(),
				p.getAnnualRate(), fee, p.getGraceDays(), p.getLateFeeRate(), p.isActive());
		BigDecimal maxApr = maxApr(terms);
		BigDecimal cap = properties.finance().aprWarningCap();
		return new ProductResponse(p.getId(), p.getCode(), p.getName(), p.getDescription(), p.getMinAmount(),
				p.getMaxAmount(), p.getMinTerm(), p.getMaxTerm(), p.getFrequency(), p.getInterestMethod(),
				Percent.plain(p.getAnnualRate()),
				new Fee(fee.type(), (fee.type() == FeeType.PERCENT) ? Percent.plain(fee.value()) : fee.value()),
				p.getGraceDays(), Percent.plain(p.getLateFeeRate()), p.isActive(), p.getVersion(), Percent.of(maxApr),
				maxApr.compareTo(cap) > 0);
	}

}
