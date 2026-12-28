package main

import (
    "bufio"
    "fmt"
    "os"
    "os/exec"
    "strings"
)

func main() {
    if len(os.Args) < 2 {
        fmt.Fprintln(os.Stderr, "usage: gouci <engine>")
        os.Exit(1)
    }
    cmd := exec.Command(os.Args[1], os.Args[2:]...)
    in, _ := cmd.StdinPipe()
    out, _ := cmd.StdoutPipe()
    cmd.Stderr = os.Stderr
    if err := cmd.Start(); err != nil {
        fmt.Fprintln(os.Stderr, err)
        os.Exit(1)
    }
    go func() {
        sc := bufio.NewScanner(out)
        for sc.Scan() {
            line := sc.Text()
            fmt.Println(line)
            if strings.TrimSpace(line) == "uciok" {
                in.Write([]byte("setoption name MultiPV value 3\n"))
            }
        }
    }()
    sc := bufio.NewScanner(os.Stdin)
    for sc.Scan() {
        line := sc.Text()
        t := strings.TrimSpace(line)
        if strings.HasPrefix(t, "go ") {
            parts := strings.Fields(t)
            found := false
            for i := 0; i < len(parts); i++ {
                if parts[i] == "depth" && i+1 < len(parts) {
                    parts[i+1] = "20"
                    found = true
                }
            }
            if !found {
                parts = append(parts, "depth", "20")
            }
            line = strings.Join(parts, " ")
        }
        in.Write([]byte(line + "\n"))
        if t == "quit" {
            break
        }
    }
    cmd.Wait()
}
