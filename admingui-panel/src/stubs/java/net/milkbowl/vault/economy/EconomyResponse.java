package net.milkbowl.vault.economy;

/** Compile-time copy of Vault's EconomyResponse, matching its constructor and fields. Not shipped in the jar. */
public class EconomyResponse {
   public enum ResponseType {
      SUCCESS(1),
      FAILURE(2),
      NOT_IMPLEMENTED(3);

      private final int id;

      ResponseType(int id) {
         this.id = id;
      }

      int getId() {
         return this.id;
      }
   }

   public final double amount;
   public final double balance;
   public final ResponseType type;
   public final String errorMessage;

   public EconomyResponse(double amount, double balance, ResponseType type, String errorMessage) {
      this.amount = amount;
      this.balance = balance;
      this.type = type;
      this.errorMessage = errorMessage;
   }

   public boolean transactionSuccess() {
      return this.type == ResponseType.SUCCESS;
   }
}
