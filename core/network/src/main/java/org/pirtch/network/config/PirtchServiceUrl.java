package org.pirtch.network.config;



import okhttp3.ConnectionSpec;

public class PirtchServiceUrl extends PirtchUrl {

  public PirtchServiceUrl(String url, TrustStore trustStore) {
    super(url, trustStore);
  }

  public PirtchServiceUrl(String url, String hostHeader, TrustStore trustStore, ConnectionSpec connectionSpec) {
    super(url, hostHeader, trustStore, connectionSpec);
  }
}
