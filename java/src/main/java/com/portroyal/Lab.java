package com.portroyal;

import com.portroyal.api.AccountApiServer;
import com.portroyal.api.AccountService;
import com.portroyal.fileaid.FileAid;
import com.portroyal.host.GreenScreenServer;
import com.portroyal.ims.DliDatabase;
import com.portroyal.ims.ImsLoader;
import com.portroyal.ims.Segment;
import com.portroyal.tdm.TestDataGenerator;

import java.util.Arrays;

/**
 * Port Royal QE Lab command line.
 *
 *   servers [apiPort hostPort bureauUrl]   start the Account API and the PRTN3270 green screen
 *   fileaid <function> <COPYBOOK> ...      File-AID lite (layout|browse|select|validate|compare|edit)
 *   tdm provision <smoke|regression|volume> [seed]
 *   ims dump                               print CUSTDB in hierarchic sequence
 */
public final class Lab {
    private Lab() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            System.out.println("usage: Lab servers|fileaid|tdm|ims ...");
            System.exit(8);
        }
        String[] rest = Arrays.copyOfRange(args, 1, args.length);
        switch (args[0]) {
            case "servers" -> {
                int apiPort = rest.length > 0 ? Integer.parseInt(rest[0]) : 8085;
                int hostPort = rest.length > 1 ? Integer.parseInt(rest[1]) : 8086;
                String bureau = rest.length > 2 ? rest[2] : "http://localhost:8099";
                AccountService svc = new AccountService(TestDataGenerator.HLQ);
                new AccountApiServer(svc, bureau).start(apiPort);
                new GreenScreenServer(svc).start(hostPort);
                System.out.printf("Account API  http://localhost:%d/api/v1/health%nPRTN3270     http://localhost:%d/  (QEUSER1 / PORT2026)%n",
                        apiPort, hostPort);
                Thread.currentThread().join();
            }
            case "fileaid" -> System.exit(FileAid.cli(rest));
            case "tdm" -> {
                if (rest.length < 2 || !rest[0].equals("provision")) {
                    System.out.println("usage: tdm provision smoke|regression|volume [seed]");
                    System.exit(8);
                }
                TestDataGenerator.provision(rest[1], rest.length > 2 ? Long.parseLong(rest[2]) : 26L);
                System.out.println("TDM profile " + rest[1] + " provisioned to " + TestDataGenerator.HLQ + ".*");
            }
            case "ims" -> {
                DliDatabase db = ImsLoader.loadCustdb(TestDataGenerator.HLQ);
                for (Segment s : db.hierarchicSequence()) {
                    System.out.println("  ".repeat(s.def().level() - 1) + s);
                }
            }
            default -> {
                System.out.println("unknown command " + args[0]);
                System.exit(8);
            }
        }
    }
}
