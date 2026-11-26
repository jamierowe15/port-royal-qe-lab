      *================================================================*
      * ACCTREC  - ACCOUNT MASTER RECORD            LRECL=100  RECFM=FB *
      * PORT ROYAL QE LAB - RETAIL DEPOSIT ACCOUNTS                     *
      *================================================================*
       01  ACCT-REC.
           05  ACCT-ID             PIC X(10).
           05  ACCT-CUST-ID        PIC X(08).
           05  ACCT-TYPE           PIC X(03).
               88  ACCT-CHEQUING             VALUE 'CHQ'.
               88  ACCT-SAVINGS              VALUE 'SAV'.
           05  ACCT-STATUS         PIC X(01).
               88  ACCT-ACTIVE               VALUE 'A'.
               88  ACCT-CLOSED               VALUE 'C'.
               88  ACCT-FROZEN               VALUE 'F'.
           05  ACCT-NAME           PIC X(30).
           05  ACCT-BAL            PIC S9(09)V99
                                   SIGN TRAILING SEPARATE.
           05  ACCT-OD-LIMIT       PIC 9(07)V99.
           05  ACCT-LAST-TXN-DATE  PIC X(08).
           05  FILLER              PIC X(19).
