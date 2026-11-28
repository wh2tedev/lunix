package org.lunix

/** Login banner. Every value shown is read from the running system. */
val WELCOME = """
if [ -t 1 ]; then
  m='\033[1;35m'; c='\033[1;36m'; y='\033[1;33m'; d='\033[2m'; n='\033[0m'
  printf '\n'
  printf "${'$'}{y}      _..._      ${'$'}{n}\n"
  printf "${'$'}{y}    .::'          ${'$'}{m}L U N I X${'$'}{n}\n"
  printf "${'$'}{y}   :::            ${'$'}{n}%s\n" "${'$'}(. /etc/os-release; echo "${'$'}PRETTY_NAME")"
  printf "${'$'}{y}   '::.           ${'$'}{n}%s, %s packages\n" "${'$'}(uname -m)" "${'$'}(dpkg-query -f . -W | wc -c)"
  printf "${'$'}{y}     '::..._      ${'$'}{n}%s free\n" "${'$'}(df -h / 2>/dev/null | awk 'NR==2{print ${'$'}4}')"
  printf "\n  ${'$'}{c}%s${'$'}{n}\n" "${'$'}(cat /etc/lunix-greeting)"
  printf "  ${'$'}{d}apt update && apt upgrade${'$'}{n}\n\n"
  unset m c y d n
fi
""".trimStart()
