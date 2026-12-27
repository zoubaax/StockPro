package ma.upf.stockpro.billing.customs;

import java.math.BigDecimal;
import jakarta.jws.WebMethod;
import jakarta.jws.WebParam;
import jakarta.jws.WebService;
import jakarta.jws.soap.SOAPBinding;

@WebService(name="CustomsDutyPort", targetNamespace="urn:stockpro:customs:v1")
@SOAPBinding(parameterStyle=SOAPBinding.ParameterStyle.WRAPPED)
public interface CustomsDutyPort {
    @WebMethod(operationName="calculateDuties")
    CustomsDutyResult calculateDuties(@WebParam(name="nomenclatureCode") String nomenclatureCode,
            @WebParam(name="originCountry") String originCountry,
            @WebParam(name="customsValueMad") BigDecimal customsValueMad);
}
