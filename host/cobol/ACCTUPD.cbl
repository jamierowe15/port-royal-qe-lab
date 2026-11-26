      *================================================================*
      * PROGRAM  : ACCTUPD                                             *
      * SYSTEM   : PORT ROYAL RETAIL DEPOSITS (QE LAB)                 *
      * PURPOSE  : DAILY BATCH POSTING. MATCH-MERGES THE SORTED        *
      *            TRANSACTION FILE AGAINST THE ACCOUNT MASTER,        *
      *            WRITES A NEW MASTER, A POSTED-TXN LOG (DB2 LOAD),   *
      *            A REJECT FILE AND A CONTROL REPORT.                 *
      * DD NAMES : MASTIN  TRANIN  MASTOUT  TXNLOG  REJECTS  RPTOUT    *
      * PARM     : REL=2.0 (PRODUCTION)  REL=2.1 (RELEASE CANDIDATE)   *
      * RC       : 0 = CLEAN, 4 = REJECTS WRITTEN, 12 = FILE ERROR     *
      *================================================================*
       IDENTIFICATION DIVISION.
       PROGRAM-ID. ACCTUPD.
       ENVIRONMENT DIVISION.
       INPUT-OUTPUT SECTION.
       FILE-CONTROL.
           SELECT MAST-IN  ASSIGN TO "MASTIN"
                  ORGANIZATION IS LINE SEQUENTIAL
                  FILE STATUS IS WS-FS-MASTIN.
           SELECT TRAN-IN  ASSIGN TO "TRANIN"
                  ORGANIZATION IS LINE SEQUENTIAL
                  FILE STATUS IS WS-FS-TRANIN.
           SELECT MAST-OUT ASSIGN TO "MASTOUT"
                  ORGANIZATION IS LINE SEQUENTIAL
                  FILE STATUS IS WS-FS-MASTOUT.
           SELECT TXN-LOG  ASSIGN TO "TXNLOG"
                  ORGANIZATION IS LINE SEQUENTIAL
                  FILE STATUS IS WS-FS-TXNLOG.
           SELECT REJ-OUT  ASSIGN TO "REJECTS"
                  ORGANIZATION IS LINE SEQUENTIAL
                  FILE STATUS IS WS-FS-REJECTS.
           SELECT RPT-OUT  ASSIGN TO "RPTOUT"
                  ORGANIZATION IS LINE SEQUENTIAL
                  FILE STATUS IS WS-FS-RPTOUT.
       DATA DIVISION.
       FILE SECTION.
       FD  MAST-IN.
           COPY ACCTREC.
       FD  TRAN-IN.
           COPY TRANREC.
       FD  MAST-OUT.
       01  MAST-OUT-REC            PIC X(100).
       FD  TXN-LOG.
           COPY TXNLOG.
       FD  REJ-OUT.
           COPY ERRREC.
       FD  RPT-OUT.
       01  RPT-LINE                PIC X(80).

       WORKING-STORAGE SECTION.
       01  WS-FILE-STATUSES.
           05  WS-FS-MASTIN        PIC XX.
           05  WS-FS-TRANIN        PIC XX.
           05  WS-FS-MASTOUT       PIC XX.
           05  WS-FS-TXNLOG        PIC XX.
           05  WS-FS-REJECTS       PIC XX.
           05  WS-FS-RPTOUT        PIC XX.
       01  WS-PARM                 PIC X(80) VALUE SPACES.
       01  WS-RELEASE              PIC X(03) VALUE '2.0'.
           88  WS-REL-21                     VALUE '2.1'.
       01  WS-KEYS.
           05  WS-MAST-KEY         PIC X(10).
           05  WS-TRAN-KEY         PIC X(10).
           05  WS-PREV-TRAN-KEY    PIC X(10) VALUE LOW-VALUES.
       01  WS-AVAILABLE            PIC S9(10)V99.
       01  WS-COUNTERS.
           05  WS-MAST-READ        PIC 9(07) VALUE 0.
           05  WS-MAST-WRITTEN     PIC 9(07) VALUE 0.
           05  WS-TRAN-READ        PIC 9(07) VALUE 0.
           05  WS-TRAN-POSTED      PIC 9(07) VALUE 0.
           05  WS-TRAN-REJECTED    PIC 9(07) VALUE 0.
       01  WS-TOTALS.
           05  WS-TOT-DEPOSITS     PIC 9(11)V99 VALUE 0.
           05  WS-TOT-WITHDRAWALS  PIC 9(11)V99 VALUE 0.
           05  WS-TOT-FEES         PIC 9(11)V99 VALUE 0.
       01  WS-REASON.
           05  WS-REASON-CODE      PIC X(04).
           05  WS-REASON-TEXT      PIC X(26).
       01  WS-RPT-DETAIL.
           05  WS-RPT-LABEL        PIC X(30).
           05  WS-RPT-VALUE        PIC Z,ZZZ,ZZZ,ZZ9.99.
           05  FILLER              PIC X(34) VALUE SPACES.
       01  WS-RPT-COUNT.
           05  WS-RPT-CLABEL       PIC X(30).
           05  WS-RPT-CVALUE       PIC Z,ZZZ,ZZ9.
           05  FILLER              PIC X(41) VALUE SPACES.
       01  WS-CURRENT-DATE         PIC X(21).

       PROCEDURE DIVISION.
       0000-MAIN.
           PERFORM 1000-INITIALIZE
           PERFORM 2000-PROCESS
               UNTIL WS-MAST-KEY = HIGH-VALUES
                 AND WS-TRAN-KEY = HIGH-VALUES
           PERFORM 8000-REPORT
           PERFORM 9000-TERMINATE
           STOP RUN.

       1000-INITIALIZE.
           ACCEPT WS-PARM FROM COMMAND-LINE
           IF WS-PARM(1:4) = 'REL='
               MOVE WS-PARM(5:3) TO WS-RELEASE
           END-IF
           DISPLAY 'ACCTUPD  STARTED  RELEASE=' WS-RELEASE
           OPEN INPUT  MAST-IN TRAN-IN
                OUTPUT MAST-OUT TXN-LOG REJ-OUT RPT-OUT
           IF WS-FS-MASTIN NOT = '00' OR WS-FS-TRANIN NOT = '00'
               DISPLAY 'ACCTUPD  OPEN FAILED MASTIN=' WS-FS-MASTIN
                       ' TRANIN=' WS-FS-TRANIN
               MOVE 12 TO RETURN-CODE
               STOP RUN
           END-IF
           PERFORM 2100-READ-MASTER
           PERFORM 2200-READ-TRAN.

       2000-PROCESS.
           EVALUATE TRUE
               WHEN WS-MAST-KEY < WS-TRAN-KEY
                   PERFORM 2300-WRITE-MASTER
                   PERFORM 2100-READ-MASTER
               WHEN WS-MAST-KEY = WS-TRAN-KEY
                   PERFORM 3000-APPLY-TRAN
                   PERFORM 2200-READ-TRAN
               WHEN OTHER
                   MOVE 'R001' TO WS-REASON-CODE
                   MOVE 'ACCOUNT NOT FOUND' TO WS-REASON-TEXT
                   PERFORM 4000-REJECT
                   PERFORM 2200-READ-TRAN
           END-EVALUATE.

       2100-READ-MASTER.
           READ MAST-IN
               AT END MOVE HIGH-VALUES TO WS-MAST-KEY
               NOT AT END
                   ADD 1 TO WS-MAST-READ
                   MOVE ACCT-ID TO WS-MAST-KEY
           END-READ.

       2200-READ-TRAN.
           READ TRAN-IN
               AT END MOVE HIGH-VALUES TO WS-TRAN-KEY
               NOT AT END
                   ADD 1 TO WS-TRAN-READ
                   MOVE TRN-ACCT-ID TO WS-TRAN-KEY
                   IF WS-TRAN-KEY < WS-PREV-TRAN-KEY
                       DISPLAY 'ACCTUPD  TRANIN OUT OF SEQUENCE AT '
                               WS-TRAN-KEY
                       MOVE 12 TO RETURN-CODE
                       STOP RUN
                   END-IF
                   MOVE WS-TRAN-KEY TO WS-PREV-TRAN-KEY
           END-READ.

       2300-WRITE-MASTER.
           WRITE MAST-OUT-REC FROM ACCT-REC
           ADD 1 TO WS-MAST-WRITTEN.

       3000-APPLY-TRAN.
           MOVE SPACES TO WS-REASON
           EVALUATE TRUE
               WHEN ACCT-CLOSED
                   MOVE 'R002' TO WS-REASON-CODE
                   MOVE 'ACCOUNT CLOSED' TO WS-REASON-TEXT
               WHEN ACCT-FROZEN
                   MOVE 'R003' TO WS-REASON-CODE
                   MOVE 'ACCOUNT FROZEN' TO WS-REASON-TEXT
               WHEN TRN-AMT NOT NUMERIC
                   MOVE 'R007' TO WS-REASON-CODE
                   MOVE 'AMOUNT NOT NUMERIC' TO WS-REASON-TEXT
               WHEN TRN-DEPOSIT
                   ADD TRN-AMT TO ACCT-BAL
                   ADD TRN-AMT TO WS-TOT-DEPOSITS
               WHEN TRN-WITHDRAWAL
                   COMPUTE WS-AVAILABLE = ACCT-BAL + ACCT-OD-LIMIT
                   PERFORM 3100-CHECK-FUNDS
                   IF WS-REASON-CODE = SPACES
                       SUBTRACT TRN-AMT FROM ACCT-BAL
                       ADD TRN-AMT TO WS-TOT-WITHDRAWALS
                   END-IF
               WHEN TRN-FEE
                   SUBTRACT TRN-AMT FROM ACCT-BAL
                   ADD TRN-AMT TO WS-TOT-FEES
               WHEN TRN-CLOSE
                   IF ACCT-BAL = 0
                       SET ACCT-CLOSED TO TRUE
                   ELSE
                       MOVE 'R005' TO WS-REASON-CODE
                       MOVE 'BALANCE NOT ZERO' TO WS-REASON-TEXT
                   END-IF
               WHEN OTHER
                   MOVE 'R006' TO WS-REASON-CODE
                   MOVE 'INVALID TRAN CODE' TO WS-REASON-TEXT
           END-EVALUATE
           IF WS-REASON-CODE = SPACES
               MOVE TRN-DATE TO ACCT-LAST-TXN-DATE
               PERFORM 3200-LOG-POSTED
           ELSE
               PERFORM 4000-REJECT
           END-IF.

       3100-CHECK-FUNDS.
      *    BUSINESS RULE BR-04: A WITHDRAWAL IS ALLOWED WHEN THE AMOUNT
      *    IS LESS THAN OR EQUAL TO BALANCE + OVERDRAFT LIMIT.
           IF WS-REL-21
      *        RELEASE 2.1 CANDIDATE - REFACTORED CHECK (SEEDED DEFECT)
               IF TRN-AMT >= WS-AVAILABLE
                   MOVE 'R004' TO WS-REASON-CODE
                   MOVE 'INSUFFICIENT FUNDS' TO WS-REASON-TEXT
               END-IF
           ELSE
               IF TRN-AMT > WS-AVAILABLE
                   MOVE 'R004' TO WS-REASON-CODE
                   MOVE 'INSUFFICIENT FUNDS' TO WS-REASON-TEXT
               END-IF
           END-IF.

       3200-LOG-POSTED.
           MOVE SPACES        TO TXNLOG-REC
           MOVE TRN-ACCT-ID   TO LOG-ACCT-ID
           MOVE TRN-SEQ       TO LOG-SEQ
           MOVE TRN-CODE      TO LOG-CODE
           MOVE TRN-AMT       TO LOG-AMT
           MOVE TRN-DATE      TO LOG-DATE
           MOVE TRN-CHANNEL   TO LOG-CHANNEL
           MOVE ACCT-BAL      TO LOG-NEW-BAL
           MOVE 'P'           TO LOG-STATUS
           WRITE TXNLOG-REC
           ADD 1 TO WS-TRAN-POSTED.

       4000-REJECT.
           MOVE SPACES          TO ERR-REC
           MOVE TRN-ACCT-ID     TO ERR-ACCT-ID
           MOVE TRN-SEQ         TO ERR-SEQ
           MOVE TRN-CODE        TO ERR-CODE
           MOVE TRAN-REC(19:9)  TO ERR-AMT
           MOVE TRN-DATE        TO ERR-DATE
           MOVE TRN-CHANNEL     TO ERR-CHANNEL
           MOVE WS-REASON-CODE  TO ERR-REASON-CODE
           MOVE WS-REASON-TEXT  TO ERR-REASON-TEXT
           WRITE ERR-REC
           ADD 1 TO WS-TRAN-REJECTED.

       8000-REPORT.
           MOVE FUNCTION CURRENT-DATE TO WS-CURRENT-DATE
           MOVE ALL '=' TO RPT-LINE
           WRITE RPT-LINE
           MOVE SPACES TO RPT-LINE
           STRING 'PORT ROYAL DEPOSITS - ACCTUPD CONTROL REPORT  REL='
                  WS-RELEASE '  ' WS-CURRENT-DATE(1:8)
                  DELIMITED BY SIZE INTO RPT-LINE
           WRITE RPT-LINE
           MOVE ALL '=' TO RPT-LINE
           WRITE RPT-LINE
           MOVE 'MASTER RECORDS READ'      TO WS-RPT-CLABEL
           MOVE WS-MAST-READ               TO WS-RPT-CVALUE
           WRITE RPT-LINE FROM WS-RPT-COUNT
           MOVE 'MASTER RECORDS WRITTEN'   TO WS-RPT-CLABEL
           MOVE WS-MAST-WRITTEN            TO WS-RPT-CVALUE
           WRITE RPT-LINE FROM WS-RPT-COUNT
           MOVE 'TRANSACTIONS READ'        TO WS-RPT-CLABEL
           MOVE WS-TRAN-READ               TO WS-RPT-CVALUE
           WRITE RPT-LINE FROM WS-RPT-COUNT
           MOVE 'TRANSACTIONS POSTED'      TO WS-RPT-CLABEL
           MOVE WS-TRAN-POSTED             TO WS-RPT-CVALUE
           WRITE RPT-LINE FROM WS-RPT-COUNT
           MOVE 'TRANSACTIONS REJECTED'    TO WS-RPT-CLABEL
           MOVE WS-TRAN-REJECTED           TO WS-RPT-CVALUE
           WRITE RPT-LINE FROM WS-RPT-COUNT
           MOVE 'TOTAL DEPOSITS'           TO WS-RPT-LABEL
           MOVE WS-TOT-DEPOSITS            TO WS-RPT-VALUE
           WRITE RPT-LINE FROM WS-RPT-DETAIL
           MOVE 'TOTAL WITHDRAWALS'        TO WS-RPT-LABEL
           MOVE WS-TOT-WITHDRAWALS         TO WS-RPT-VALUE
           WRITE RPT-LINE FROM WS-RPT-DETAIL
           MOVE 'TOTAL FEES'               TO WS-RPT-LABEL
           MOVE WS-TOT-FEES                TO WS-RPT-VALUE
           WRITE RPT-LINE FROM WS-RPT-DETAIL.

       9000-TERMINATE.
           CLOSE MAST-IN TRAN-IN MAST-OUT TXN-LOG REJ-OUT RPT-OUT
           DISPLAY 'ACCTUPD  MASTER READ=' WS-MAST-READ
                   ' TRAN READ=' WS-TRAN-READ
                   ' POSTED=' WS-TRAN-POSTED
                   ' REJECTED=' WS-TRAN-REJECTED
           IF WS-TRAN-REJECTED > 0
               MOVE 4 TO RETURN-CODE
           ELSE
               MOVE 0 TO RETURN-CODE
           END-IF.
