      *================================================================*
      * TRANREC  - DAILY TRANSACTION RECORD         LRECL=050  RECFM=FB *
      *================================================================*
       01  TRAN-REC.
           05  TRN-ACCT-ID         PIC X(10).
           05  TRN-SEQ             PIC 9(06).
           05  TRN-CODE            PIC X(02).
               88  TRN-DEPOSIT               VALUE 'DP'.
               88  TRN-WITHDRAWAL            VALUE 'WD'.
               88  TRN-FEE                   VALUE 'FE'.
               88  TRN-CLOSE                 VALUE 'CL'.
           05  TRN-AMT             PIC 9(07)V99.
           05  TRN-DATE            PIC X(08).
           05  TRN-CHANNEL         PIC X(03).
           05  FILLER              PIC X(12).
