      *================================================================*
      * TXNLOG   - POSTED TRANSACTION LOG (DB2 LOAD) LRECL=064 RECFM=FB *
      *================================================================*
       01  TXNLOG-REC.
           05  LOG-ACCT-ID         PIC X(10).
           05  LOG-SEQ             PIC 9(06).
           05  LOG-CODE            PIC X(02).
           05  LOG-AMT             PIC 9(07)V99.
           05  LOG-DATE            PIC X(08).
           05  LOG-CHANNEL         PIC X(03).
           05  FILLER              PIC X(12).
           05  LOG-NEW-BAL         PIC S9(09)V99
                                   SIGN TRAILING SEPARATE.
           05  LOG-STATUS          PIC X(01).
           05  FILLER              PIC X(01).
