# Json – minimal JSON writer

## Logic
```
write(value):
    null -> "null" ; Boolean -> true/false ; Number -> finite ? number : null
    String / enum -> quoted with escapes (\" \\ \n \r \t, control chars as \uXXXX)
    Map -> {"k":v,...} ; Collection / array -> [v,...] ; other -> quoted toString()
```
No external dependency.
