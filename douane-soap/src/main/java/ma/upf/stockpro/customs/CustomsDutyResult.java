package ma.upf.stockpro.customs;

import java.math.BigDecimal;
import java.time.Instant;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlType;

@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name="CustomsDutyResult", propOrder={"tariffCode", "originCountry", "customsValueMad", "dutyRatePercent",
        "vatRatePercent", "dutyMad", "vatMad", "serviceFeeMad", "totalTaxesMad", "quotedAt", "simulated"})
public class CustomsDutyResult {
    private String tariffCode;
    private String originCountry;
    private BigDecimal customsValueMad;
    private BigDecimal dutyRatePercent;
    private BigDecimal vatRatePercent;
    private BigDecimal dutyMad;
    private BigDecimal vatMad;
    private BigDecimal serviceFeeMad;
    private BigDecimal totalTaxesMad;
    private String quotedAt;
    private boolean simulated;

    public CustomsDutyResult() {}
    public CustomsDutyResult(String tariffCode, String originCountry, BigDecimal customsValueMad,
            BigDecimal dutyRatePercent, BigDecimal vatRatePercent, BigDecimal dutyMad, BigDecimal vatMad,
            BigDecimal serviceFeeMad, BigDecimal totalTaxesMad, String quotedAt, boolean simulated) {
        this.tariffCode=tariffCode; this.originCountry=originCountry; this.customsValueMad=customsValueMad;
        this.dutyRatePercent=dutyRatePercent; this.vatRatePercent=vatRatePercent; this.dutyMad=dutyMad;
        this.vatMad=vatMad; this.serviceFeeMad=serviceFeeMad; this.totalTaxesMad=totalTaxesMad;
        this.quotedAt=quotedAt; this.simulated=simulated;
    }
    public String getTariffCode() { return tariffCode; }
    public String getOriginCountry() { return originCountry; }
    public BigDecimal getCustomsValueMad() { return customsValueMad; }
    public BigDecimal getDutyRatePercent() { return dutyRatePercent; }
    public BigDecimal getVatRatePercent() { return vatRatePercent; }
    public BigDecimal getDutyMad() { return dutyMad; }
    public BigDecimal getVatMad() { return vatMad; }
    public BigDecimal getServiceFeeMad() { return serviceFeeMad; }
    public BigDecimal getTotalTaxesMad() { return totalTaxesMad; }
    public String getQuotedAt() { return quotedAt; }
    public boolean isSimulated() { return simulated; }
}
