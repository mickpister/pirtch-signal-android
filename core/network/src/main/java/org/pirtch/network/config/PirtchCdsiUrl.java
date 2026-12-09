package org.pirtch.network.config;



import okhttp3.ConnectionSpec;

public class PirtchCdsiUrl extends PirtchUrl {

  public PirtchCdsiUrl(String url, TrustStore trustStore) {
    super(url, trustStore);
  }

  public PirtchCdsiUrl(String url, String hostHeader, TrustStore trustStore, ConnectionSpec connectionSpec) {
    super(url, hostHeader, trustStore, connectionSpec);
  }
}
