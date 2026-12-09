package org.pirtch.network.config;



import okhttp3.ConnectionSpec;

public class PirtchStorageUrl extends PirtchUrl {

  public PirtchStorageUrl(String url, TrustStore trustStore) {
    super(url, trustStore);
  }

  public PirtchStorageUrl(String url, String hostHeader, TrustStore trustStore, ConnectionSpec connectionSpec) {
    super(url, hostHeader, trustStore, connectionSpec);
  }
}
