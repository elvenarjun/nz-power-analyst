package nz.power.emi.source;

import java.net.URI;
import java.time.YearMonth;

/** One monthly EMI file. */
public record EmiFile(Dataset dataset, YearMonth month, String fileName, URI url) {
}
