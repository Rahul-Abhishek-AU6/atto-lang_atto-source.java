package dev.oreslang.compiler.sql;

import dev.oreslang.parser.SqlNamedSchemaUnitV1;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;

/** Standalone restricted-source exporter; not the general attoc build CLI. */
public final class SqlCheckedExportCli {
    private SqlCheckedExportCli() { }
    public static void main(String[] args){System.exit(run(args,System.out,System.err));}
    public static int run(String[] args,PrintStream out,PrintStream err){
        if(args.length==1 && args[0].equals("--help")){
            out.println("Usage: SqlCheckedExportCli --emit-checked-strings <package> <logical-path> <source-file> <fresh-output-directory>");return 0;
        }
        if(args.length!=5 || !args[0].equals("--emit-checked-strings")){err.println("Invalid arguments; use --help");return 2;}
        try{
            byte[] source;
            try(var in=Files.newInputStream(Path.of(args[3]))){source=in.readNBytes(65537);}
            if(source.length>65536){err.println("Source budget exceeded");return 2;}
            var checked=SqlNamedSchemaUnitV1.exportDeclared(Path.of(args[4]),args[1],args[2],source);
            out.println("Exported "+checked.size()+" checked SQL occurrences");return 0;
        }catch(IllegalArgumentException | SqlQueryCheckerV1.SqlCheckException e){err.println("Invalid checked SQL source or arguments");return 2;}
        catch(IOException e){err.println("Source read or artifact publication failed");return 1;}
    }
}
