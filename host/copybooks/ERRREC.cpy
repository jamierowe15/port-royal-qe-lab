      *================================================================*
      * ERRREC   - REJECTED TRANSACTION RECORD      LRECL=080  RECFM=FB *
      *================================================================*
       01  ERR-REC.
           05  ERR-ACCT-ID         PIC X(10).
           05  ERR-SEQ             PIC 9(06).
           05  ERR-CODE            PIC X(02).
           05  ERR-AMT             PIC X(09).
           05  ERR-DATE            PIC X(08).
           05  ERR-CHANNEL         PIC X(03).
           05  FILLER              PIC X(12).
           05  ERR-REASON-CODE     PIC X(04).
           05  ERR-REASON-TEXT     PIC X(26).
