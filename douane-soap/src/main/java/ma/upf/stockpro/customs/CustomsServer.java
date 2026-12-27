package ma.upf.stockpro.customs;

import org.apache.cxf.jaxws.JaxWsServerFactoryBean;

public final class CustomsServer {
    private CustomsServer() {}
    public static void main(String[] args) {
        int port = Integer.parseInt(System.getenv().getOrDefault("CUSTOMS_SOAP_PORT", "8085"));
        String path = System.getenv().getOrDefault("CUSTOMS_SOAP_PATH", "/services/customs");
        String bindHost = System.getenv().getOrDefault("CUSTOMS_SOAP_BIND_HOST", "127.0.0.1");
        String publishedUrl = System.getenv().getOrDefault("CUSTOMS_SOAP_PUBLISHED_URL", "http://localhost:" + port + path);
        var factory = new JaxWsServerFactoryBean();
        factory.setServiceClass(CustomsDutyPort.class);
        factory.setServiceBean(new CustomsDutyService());
        factory.setAddress("http://" + bindHost + ":" + port + path);
        factory.setPublishedEndpointUrl(publishedUrl);
        var server = factory.create();
        Runtime.getRuntime().addShutdownHook(new Thread(server::destroy));
        System.out.println("Customs SOAP simulator ready at " + publishedUrl + "?wsdl");
    }
}
