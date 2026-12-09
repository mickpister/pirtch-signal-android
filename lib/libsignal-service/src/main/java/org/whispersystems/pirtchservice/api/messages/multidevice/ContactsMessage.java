package org.whispersystems.pirtchservice.api.messages.multidevice;


import org.whispersystems.pirtchservice.api.messages.PirtchServiceAttachment;

public class ContactsMessage {

  private final PirtchServiceAttachment contacts;
  private final boolean                 complete;

  public ContactsMessage(PirtchServiceAttachment contacts, boolean complete) {
    this.contacts = contacts;
    this.complete = complete;
  }

  public PirtchServiceAttachment getContactsStream() {
    return contacts;
  }

  public boolean isComplete() {
    return complete;
  }
}
