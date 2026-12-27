package ma.upf.stockpro.customs;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Locale;
import jakarta.jws.WebService;

@WebService(endpointInterface="ma.upf.stockpro.customs.CustomsDutyPort", serviceName="CustomsDutyService",
        portName="CustomsDutyPort", targetNamespace="urn:stockpro:customs:v1")
public class CustomsDutyService implements CustomsDutyPort {
    private static final BigDecimal VAT = new BigDecimal("20.00");
    private static final BigDecimal SERVICE_FEE = new BigDecimal("15.00");

    @Override
    public CustomsDutyResult calculateDuties(String nomenclatureCode, String originCountry, BigDecimal customsValueMad) {
        String code = nomenclatureCode == null ? "" : nomenclatureCode.strip();
        String origin = originCountry == null ? "" : originCountry.strip().toUpperCase(Locale.ROOT);
        if (!code.matches("[0-9]{6,10}") || !origin.matches("[A-Z]{2}") || customsValueMad == null
                || customsValueMad.signum() <= 0 || customsValueMad.scale() > 2)
            throw new IllegalArgumentException("Use a 6–10 digit tariff code, ISO alpha-2 origin and positive MAD value with at most two decimals.");

        BigDecimal dutyRate = rate(code, origin);
        BigDecimal duty = customsValueMad.multiply(dutyRate).movePointLeft(2).setScale(2, RoundingMode.HALF_UP);
        BigDecimal vatBase = customsValueMad.add(duty);
        BigDecimal vat = vatBase.multiply(VAT).movePointLeft(2).setScale(2, RoundingMode.HALF_UP);
        BigDecimal total = duty.add(vat).add(SERVICE_FEE).setScale(2, RoundingMode.HALF_UP);
        return new CustomsDutyResult(code, origin, customsValueMad.setScale(2, RoundingMode.HALF_UP), dutyRate,
                VAT, duty, vat, SERVICE_FEE, total, Instant.now().toString(), true);
    }

    private BigDecimal rate(String code, String origin) {
        if (code.startsWith("0901")) return new BigDecimal(origin.equals("BR") ? "2.50" : "5.00");
        if (code.startsWith("61") || code.startsWith("62")) return new BigDecimal("17.50");
        if (code.startsWith("84") || code.startsWith("85")) return new BigDecimal(origin.equals("CN") ? "10.00" : "5.00");
        return new BigDecimal("5.00");
    }
}
